import shutil
import sqlite3
import tempfile
import unittest
from pathlib import Path

import recover_debug_room_database as recovery


def test_directory():
    temporary_root = Path(__file__).resolve().parent / ".test-tmp"
    temporary_root.mkdir(exist_ok=True)
    return tempfile.TemporaryDirectory(dir=temporary_root)


class DebugDatabaseRecoveryTest(unittest.TestCase):
    def test_reads_wal_snapshot_and_omits_raw_text_from_json_rows(self):
        with test_directory() as temporary:
            root = Path(temporary)
            database_path = root / recovery.DATABASE_NAME
            connection = sqlite3.connect(database_path)
            try:
                connection.execute("PRAGMA journal_mode=WAL")
                connection.execute(
                    "CREATE TABLE metric_observations ("
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    "metricKey TEXT NOT NULL, value REAL NOT NULL, unit TEXT NOT NULL, "
                    "measuredAt INTEGER, importedAt INTEGER NOT NULL, source TEXT NOT NULL, "
                    "sourceRecordId TEXT NOT NULL, confidence REAL NOT NULL, rawText TEXT)"
                )
                connection.execute(
                    "CREATE UNIQUE INDEX index_metric_observations_source_sourceRecordId "
                    "ON metric_observations (source, sourceRecordId)"
                )
                connection.execute("CREATE INDEX index_metric_observations_metricKey_measuredAt "
                                   "ON metric_observations (metricKey, measuredAt)")
                connection.execute("PRAGMA user_version=1")
                connection.execute(
                    "INSERT INTO metric_observations VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    (
                        91,
                        "hrv_rmssd",
                        -12345678901234.67,
                        "ms Ω",
                        -1700000000123,
                        1700000001456,
                        "health_connect/источник",
                        "record:точный-id",
                        0.65000004,
                        "private OCR text",
                    ),
                )
                connection.commit()

                snapshot_dir = root / "snapshot"
                snapshot_dir.mkdir()
                snapshot_files = [database_path]
                for suffix in ("-wal", "-shm"):
                    sidecar = Path(f"{database_path}{suffix}")
                    if sidecar.exists():
                        snapshot_files.append(sidecar)
                extracted_files = []
                for source in snapshot_files:
                    destination = snapshot_dir / source.name
                    shutil.copy2(source, destination)
                    extracted_files.append(destination)

                rows, user_version = recovery.read_and_validate_rows(extracted_files, temporary_root=root)
            finally:
                connection.close()

            self.assertEqual(1, user_version)
            self.assertEqual(1, len(rows))
            self.assertEqual("ms Ω", rows[0]["unit"])
            self.assertEqual("health_connect/источник", rows[0]["source"])
            self.assertEqual("record:точный-id", rows[0]["sourceRecordId"])
            self.assertEqual(-1700000000123, rows[0]["measuredAt"])
            self.assertEqual(-12345678901234.67, rows[0]["value"])
            self.assertNotIn("rawText", rows[0])
            self.assertNotIn("private OCR text", str(rows[0]))

    def test_refuses_a_room_schema_version_it_does_not_understand(self):
        with test_directory() as temporary:
            root = Path(temporary)
            database_path = root / recovery.DATABASE_NAME
            connection = sqlite3.connect(database_path)
            try:
                connection.execute("PRAGMA journal_mode=WAL")
                connection.execute(
                    "CREATE TABLE metric_observations ("
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    "metricKey TEXT NOT NULL, value REAL NOT NULL, unit TEXT NOT NULL, "
                    "measuredAt INTEGER, importedAt INTEGER NOT NULL, source TEXT NOT NULL, "
                    "sourceRecordId TEXT NOT NULL, confidence REAL NOT NULL, rawText TEXT)"
                )
                connection.execute("PRAGMA user_version=2")
                connection.commit()
                snapshot_files = [database_path]
                snapshot_files.extend(
                    Path(f"{database_path}{suffix}")
                    for suffix in ("-wal", "-shm")
                    if Path(f"{database_path}{suffix}").exists()
                )
                with self.assertRaisesRegex(RuntimeError, "user_version 1"):
                    recovery.read_and_validate_rows(snapshot_files, temporary_root=root)
            finally:
                connection.close()


if __name__ == "__main__":
    unittest.main()
