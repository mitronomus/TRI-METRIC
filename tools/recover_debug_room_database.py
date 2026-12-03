#!/usr/bin/env python3
"""Extract TRI-METRIC's debug Room database and create an importable JSON backup."""

from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import sqlite3
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path


PACKAGE = "com.trimetric.app"
DATABASE_NAME = "tri_metric_local.db"
TABLE_COLUMNS = (
    "id",
    "metricKey",
    "value",
    "unit",
    "measuredAt",
    "importedAt",
    "source",
    "sourceRecordId",
    "confidence",
    "rawText",
)
BACKUP_FORMAT = "com.trimetric.room-backup"
BACKUP_VERSION = 1


def run_adb(adb: str, serial: str | None, *arguments: str) -> subprocess.CompletedProcess[bytes]:
    command = [adb]
    if serial:
        command.extend(("-s", serial))
    command.extend(arguments)
    return subprocess.run(command, capture_output=True, check=False)


def choose_device(adb: str, requested_serial: str | None) -> str:
    result = run_adb(adb, None, "devices")
    if result.returncode != 0:
        raise RuntimeError(result.stderr.decode(errors="replace").strip() or "Команда adb devices завершилась ошибкой")

    devices = [
        line.split()[0]
        for line in result.stdout.decode(errors="replace").splitlines()[1:]
        if len(line.split()) >= 2 and line.split()[1] == "device"
    ]
    if requested_serial:
        if requested_serial not in devices:
            raise RuntimeError(f"Устройство {requested_serial} не подключено или не авторизовано")
        return requested_serial
    if len(devices) != 1:
        raise RuntimeError("Подключи ровно одно авторизованное устройство или укажи --serial")
    return devices[0]


def require_success(result: subprocess.CompletedProcess[bytes], operation: str) -> None:
    if result.returncode != 0:
        detail = result.stderr.decode(errors="replace").strip()
        raise RuntimeError(f"{operation}: {detail or 'команда завершилась ошибкой'}")


def extract_database(adb: str, serial: str, output_dir: Path) -> list[Path]:
    stopped = run_adb(adb, serial, "shell", "am", "force-stop", PACKAGE)
    require_success(stopped, "Не удалось остановить приложение")

    names = (DATABASE_NAME, f"{DATABASE_NAME}-wal", f"{DATABASE_NAME}-shm")
    extracted: list[Path] = []
    for name in names:
        remote_path = f"databases/{name}"
        exists = run_adb(adb, serial, "shell", "run-as", PACKAGE, "test", "-f", remote_path)
        if exists.returncode != 0:
            if name == DATABASE_NAME:
                raise RuntimeError(
                    "База не найдена или run-as недоступен. Установленная версия должна быть debug-сборкой."
                )
            continue

        result = run_adb(adb, serial, "exec-out", "run-as", PACKAGE, "cat", remote_path)
        require_success(result, f"Не удалось извлечь {name}")
        destination = output_dir / name
        destination.write_bytes(result.stdout)
        extracted.append(destination)

    return extracted


def read_and_validate_rows(database_path: Path, snapshot_files: list[Path]) -> tuple[list[dict[str, object]], int]:
    with tempfile.TemporaryDirectory(prefix="tri-metric-check-") as temporary:
        snapshot_dir = Path(temporary)
        for source in snapshot_files:
            shutil.copy2(source, snapshot_dir / source.name)
        snapshot_database = snapshot_dir / DATABASE_NAME

        try:
            connection = sqlite3.connect(snapshot_database)
            try:
                integrity = connection.execute("PRAGMA integrity_check").fetchall()
                if integrity != [("ok",)]:
                    raise RuntimeError(f"SQLite integrity_check не пройден: {integrity!r}")
                columns = tuple(row[1] for row in connection.execute("PRAGMA table_info(metric_observations)"))
                if columns != TABLE_COLUMNS:
                    raise RuntimeError(f"Неожиданная схема metric_observations: {columns!r}")

                rows = connection.execute(
                    "SELECT id, metricKey, value, unit, measuredAt, importedAt, source, "
                    "sourceRecordId, confidence FROM metric_observations ORDER BY id"
                ).fetchall()
                user_version = connection.execute("PRAGMA user_version").fetchone()[0]
                if user_version != 1:
                    raise RuntimeError(
                        f"Поддерживается Room user_version 1, обнаружено {user_version}. "
                        "Обнови процедуру восстановления для этой схемы."
                    )
            finally:
                connection.close()
        except sqlite3.DatabaseError as error:
            raise RuntimeError(f"SQLite не смог открыть или проверить копию базы: {error}") from error

    records = [
        {
            "id": row[0],
            "metricKey": row[1],
            "value": row[2],
            "unit": row[3],
            "measuredAt": row[4],
            "importedAt": row[5],
            "source": row[6],
            "sourceRecordId": row[7],
            "confidence": row[8],
        }
        for row in rows
    ]
    return records, user_version


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", required=True, type=Path, help="Новая пустая папка вне репозитория")
    parser.add_argument("--serial", help="ADB serial устройства, если подключено несколько устройств")
    parser.add_argument("--adb", default="adb", help="Путь к adb, если он не находится в PATH")
    arguments = parser.parse_args()

    output_dir = arguments.output_dir.expanduser().resolve()
    repository_root = Path(__file__).resolve().parents[1]
    try:
        output_dir.relative_to(repository_root)
    except ValueError:
        pass
    else:
        raise RuntimeError("Папка назначения должна быть вне репозитория, чтобы не сохранить базу с rawText в Git")
    if output_dir.exists() and any(output_dir.iterdir()):
        raise RuntimeError("Папка назначения должна быть пустой. Существующие файлы не будут перезаписаны.")
    output_dir.mkdir(parents=True, exist_ok=True)

    serial = choose_device(arguments.adb, arguments.serial)
    print(f"Останавливаю {PACKAGE} на устройстве {serial}…")
    extracted_files = extract_database(arguments.adb, serial, output_dir)
    database_path = output_dir / DATABASE_NAME
    records, user_version = read_and_validate_rows(database_path, extracted_files)

    backup = {
        "format": BACKUP_FORMAT,
        "formatVersion": BACKUP_VERSION,
        "exportedAt": int(datetime.now(timezone.utc).timestamp() * 1000),
        "records": records,
    }
    backup_path = output_dir / "tri-metric-debug-recovery.json"
    backup_bytes = json.dumps(backup, ensure_ascii=False, allow_nan=False, indent=2).encode("utf-8") + b"\n"
    backup_path.write_bytes(backup_bytes)
    decoded_backup = json.loads(backup_path.read_text(encoding="utf-8"))
    if decoded_backup["records"] != records or any("rawText" in row for row in decoded_backup["records"]):
        raise RuntimeError("Проверка JSON-копии не прошла")

    manifest = {
        "package": PACKAGE,
        "database": DATABASE_NAME,
        "sqliteIntegrityCheck": "ok",
        "roomUserVersion": user_version,
        "recordCount": len(records),
        "files": [
            {"name": path.name, "bytes": path.stat().st_size, "sha256": sha256(path)}
            for path in [*extracted_files, backup_path]
        ],
        "rawTextIncludedInJson": False,
    }
    (output_dir / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"SQLite integrity_check: ok; Room user_version: {user_version}; измерений: {len(records)}")
    print(f"JSON-копия без rawText: {backup_path}")
    print("Исходные файлы базы, включая присутствующие WAL/SHM, сохранены отдельно.")
    print("Файлы базы содержат rawText и должны храниться как конфиденциальные данные.")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        print(f"Ошибка: {error}", file=sys.stderr)
        sys.exit(1)
