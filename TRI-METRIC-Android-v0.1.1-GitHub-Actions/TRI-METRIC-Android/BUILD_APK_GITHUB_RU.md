# Сборка TRI-METRIC через GitHub Actions

Workflow находится в `.github/workflows/build-apk.yml`. Он собирает проект из каталога `TRI-METRIC-Android-v0.1.1-GitHub-Actions/TRI-METRIC-Android`.

## Debug-сборка

- Push в `main` запускает unit-тесты и сборку `app-debug.apk`.
- Ручной запуск доступен во вкладке **Actions** через **Build TRI-METRIC APK → Run workflow**.
- Скачиваемый debug APK сохраняется как артефакт `TRI-METRIC-APK` на 30 дней.
- Debug APK использует debug-сертификат runner’а. Не рассчитывай на возможность установить следующую сборку поверх предыдущей.

## Постоянная release-подпись

Подпись настроена отдельно от debug-варианта. Для неё один раз создай keystore на доверенном компьютере и сохрани зашифрованные резервные копии ключа и паролей:

```powershell
keytool -genkeypair -v -keystore tri-metric-release.jks -alias trimetric -keyalg RSA -keysize 2048 -validity 10000
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\tri-metric-release.jks)))
```

Добавь значения в GitHub **Settings → Secrets and variables → Actions → New repository secret**:

- `TRI_METRIC_RELEASE_KEYSTORE_BASE64` — строка Base64, полученная из keystore.
- `TRI_METRIC_RELEASE_STORE_PASSWORD` — пароль keystore.
- `TRI_METRIC_RELEASE_KEY_ALIAS` — alias ключа, в примере `trimetric`.
- `TRI_METRIC_RELEASE_KEY_PASSWORD` — пароль ключа.

Сам файл keystore, Base64-строку и пароли не добавляй в Git или логи. Не пересоздавай ключ для последующих выпусков.

При ручном запуске workflow параметр `build_release` по умолчанию выключен. Включение параметра создаёт release APK на runner’е с указанным ключом. Release APK не загружается как артефакт и не публикуется этим workflow. Обычная push-сборка и debug APK не меняют подпись.

## Переход с установленного debug APK

Сначала проверь сертификат установленного APK и сравни его с целевым release-сертификатом. Если сертификаты отличаются, Android не установит release APK поверх debug-версии. Не удаляй приложение до сохранения данных.

До перехода останови debug-приложение и извлеки SQLite-файлы через ADB, включая присутствующие `tri_metric_local.db-wal` и `tri_metric_local.db-shm`. Используй `ADB_DEBUG_DATABASE_RECOVERY_RU.md` и скрипт `tools/recover_debug_room_database.py`. Продолжай только после успешного `PRAGMA integrity_check`, проверки количества строк и сохранения JSON-копии вне устройства.

После установки release-сборки импортируй JSON через приложение. Полное восстановление подходит для пустой release-базы. Объединение подходит для базы с данными и остановится без частичной записи, если совпавшие ключи источника содержат отличающиеся значения.

Для последующих обновлений сохраняй `applicationId` `com.trimetric.app`, тот же release keystore и увеличивай `versionCode`. Ветка настройки подписи не устанавливает APK и не переводит текущую debug-сборку на release-подпись автоматически.
