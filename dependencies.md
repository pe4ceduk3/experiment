# dependencies.md — разрешения и Android API для TUION

планирую под android 13+ api33

Локальное TUI-приложение: заметки, RON-конфиги, Rhai, будильники, таймеры/секундомер,
календарь-парсер, трекеры. Синхронизации и сети нет.
`minSdk = 33` (Android 13), `targetSdk = 37`.

## Итог

Обязательный минимум:

- `POST_NOTIFICATIONS` — runtime-разрешение (Android 13+), одно на всё приложение.
- `USE_EXACT_ALARM` **или** `SCHEDULE_EXACT_ALARM` — точные будильники/таймеры/напоминания.
- `RECEIVE_BOOT_COMPLETED` — перепланирование после перезагрузки.

Опционально:

- `VIBRATE` — если нужна вибрация.
- `USE_FULL_SCREEN_INTENT` — если будильник должен сам открывать экран поверх локскрина.
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` — если нужен живой фоновый таймер
  с постоянно обновляемым уведомлением.

**Не нужно:** `INTERNET`, `ACCESS_NETWORK_STATE`, `READ/WRITE_EXTERNAL_STORAGE`,
`READ_MEDIA_*`, `READ/WRITE_CALENDAR`, `CAMERA`, `RECORD_AUDIO`, геолокация, контакты,
`SYSTEM_ALERT_WINDOW`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

Минимальный `AndroidManifest.xml`:

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.USE_EXACT_ALARM" />
<!-- или вместо USE_EXACT_ALARM: -->
<!-- <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" /> -->
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />

<!-- опционально -->
<uses-permission android:name="android.permission.VIBRATE" />
<uses-permission android:name="android.permission.USE_FULL_SCREEN_INTENT" />

<!-- опционально, только для фонового таймера с живым уведомлением -->
<!--
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
-->
```

## Матрица по функциям

| Функция TUION | Разрешение | Android API | Примечание |
| --- | --- | --- | --- |
| Заметки, RON, Rhai, ручные трекеры, приватный файловый менеджер | нет | `Context.filesDir`, `getExternalFilesDir`, обычный `std::fs` в Rust | Файлы в песочнице приложения |
| Любые уведомления (напоминание, будильник, конец таймера) | `POST_NOTIFICATIONS` | `NotificationManager`, `NotificationChannel`, `Notification.Builder` | Runtime-запрос из Activity, один раз |
| Точное срабатывание (будильник, таймер, «за 10 минут») | `USE_EXACT_ALARM` **или** `SCHEDULE_EXACT_ALARM` | `AlarmManager.setAlarmClock`, `setExactAndAllowWhileIdle` | Выбрать один вариант |
| Перезагрузка / смена времени / часового пояса | `RECEIVE_BOOT_COMPLETED` | `BroadcastReceiver` на `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED` | Перепланировать из файлов |
| Экран будильника поверх локскрина | `USE_FULL_SCREEN_INTENT` | `Notification.Builder.setFullScreenIntent`, `canUseFullScreenIntent()` | Android 14+ спецдоступ |
| Живой фоновый таймер/секундомер | `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | `Service.startForeground`, тип `specialUse` | Можно не делать: хватит alarm на конец |
| Вибрация | `VIBRATE` | `VibratorManager` / `Vibrator`, `VibrationEffect` | Обычное normal-разрешение |
| Общий доступ к папке (конфиги, заметки) | нет (SAF) **или** `MANAGE_EXTERNAL_STORAGE` | `ACTION_OPEN_DOCUMENT_TREE`, `ContentResolver`, `DocumentsContract` | All-files доступ лучше не брать |
| Системный календарь | `READ_CALENDAR`, `WRITE_CALENDAR` | `CalendarContract` | Не нужно для своего файлового календаря |
| Трекер по датчикам | `ACTIVITY_RECOGNITION`, `BODY_SENSORS` | `SensorManager` | Только если реально читаешь шаги/пульс |

## 1. `POST_NOTIFICATIONS`

- Уровень: dangerous (runtime), API 33+.
- Манифест: `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />`.
- Проверка: `ContextCompat.checkSelfPermission` / `checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)`.
- Запрос: `Activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_CODE)`.
- Повторно система может не показать диалог после отказа; если пользователь отключил —
  открывать настройки уведомлений: `Settings.ACTION_APP_NOTIFICATION_SETTINGS`
  с `Settings.EXTRA_APP_PACKAGE`.
- Проверить, включены ли уведомления приложения: `NotificationManager.areNotificationsEnabled()`.

Каналы обязательны на Android 8+:

```kotlin
val manager = getSystemService(NotificationManager::class.java)

// Тихие напоминания: звук выключен
val silent = NotificationChannel("reminders", "Напоминания", NotificationManager.IMPORTANCE_DEFAULT)
silent.setSound(null, null)
manager.createNotificationChannel(silent)

// Будильник/конец таймера: важный канал
val alarm = NotificationChannel("alarms", "Будильники", NotificationManager.IMPORTANCE_HIGH)
manager.createNotificationChannel(alarm)
```

Если пользователь запретил `POST_NOTIFICATIONS`, будильник всё равно сработает как
`AlarmManager`-событие, но уведомление не покажется. Нужно показывать в UI, что напоминания
отключены.

## 2. Точные будильники и таймеры

Нужен один из двух permission (не оба), начиная с Android 12+ без него
`AlarmManager.setExact*`/`setAlarmClock` кинет `SecurityException`.

### Вариант A: `USE_EXACT_ALARM` (проще)

- API 33+, обычное разрешение, выдаётся автоматически, пользователь не может отозвать.
- Не требует похода в настройки.
- Google Play разрешает только приложениям, у которых точные будильники/таймеры/календарь —
  основная функция. Для TUION подходит по концепту, но ревью Play может придраться.
- Манифест: `<uses-permission android:name="android.permission.USE_EXACT_ALARM" />`.
- `AlarmManager.canScheduleExactAlarms()` при этом возвращает `true`.

### Вариант B: `SCHEDULE_EXACT_ALARM` (осторожнее для Play)

- API 31+, специальный доступ «Будильники и напоминания» (Alarms & reminders).
- На свежей установке Android 13+ (target 33+) **по умолчанию выключен**.
- Проверка: `alarmManager.canScheduleExactAlarms()`.
- Запрос: отправить пользователя в настройки:

```kotlin
val intent = Intent(
    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
    Uri.parse("package:$packageName"),
)
startActivity(intent)
```

- Если доступ отозван, система отменяет все точные алярмы и останавливает приложение.
  Нужно слушать `AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`
  и перепланировать всё из файлов (как после перезагрузки), а также проверять
  `canScheduleExactAlarms()` при каждом старте.
- На Android 13+ объявлять `USE_EXACT_ALARM` и `SCHEDULE_EXACT_ALARM` одновременно не нужно;
  для minSdk 33 достаточно одного.

### Какие методы AlarmManager использовать

- **Будильник** (конкретное время, важный для пользователя):
  `AlarmManager.setAlarmClock(AlarmClockInfo(triggerAtMillis, showIntent), operation)`
  - показывает иконку будильника в статус-баре;
  - не откладывается Doze-режимом;
  - `showIntent` — `PendingIntent` на открытие приложения/экрана будильника.
- **Таймер / напоминание календаря**:
  `AlarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)`
  - срабатывает в Doze;
  - повторяющиеся события не планировать через `setRepeating` — он неточный;
    Rust считает следующее срабатывание, после каждого срабатывания планируется следующее.
- `PendingIntent` для `BroadcastReceiver`: `PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE)`.
  `requestCode`/`data` должны различаться для разных событий, иначе алярмы перезапишут друг друга.
- В `BroadcastReceiver.onReceive` нельзя долго работать: взять `goAsync()` на пару секунд,
  вызвать Rust (получить текст уведомления/следующее время), показать уведомление,
  запланировать следующее срабатывание. Для долгой работы — `WorkManager`/FGS.
- `setExact*(..., OnAlarmListener, ...)` не требует разрешения, но работает только пока жив
  процесс — для будильников при закрытом приложении не подходит.
- `WAKE_LOCK` для простого постинга уведомления из `RTC_WAKEUP`-алярма не нужен.

## 3. Перезагрузка и смена времени

- Манифест: `<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />`.
- `AlarmManager`-алярмы теряются после перезагрузки. Будильники/напоминания хранятся в
  твоих текстовых файлах, поэтому receiver после рестарта читает их через Rust и
  перепланирует все ближайшие срабатывания.
- Действия:
  - `Intent.ACTION_BOOT_COMPLETED` — после загрузки;
  - `Intent.ACTION_TIME_CHANGED` (`TIME_SET`) — пользователь перевёл часы;
  - `Intent.ACTION_TIMEZONE_CHANGED` — сменился часовой пояс;
  - `Intent.ACTION_MY_PACKAGE_REPLACED` — обновление приложения (опционально).
- Receiver в манифесте:

```xml
<receiver android:name=".BootReceiver" android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.BOOT_COMPLETED" />
        <action android:name="android.intent.action.TIME_SET" />
        <action android:name="android.intent.action.TIMEZONE_CHANGED" />
    </intent-filter>
</receiver>
```

- Ограничение Android: `BOOT_COMPLETED` приходит только если пользователь хотя бы раз
  запускал приложение после установки (и не остановил его принудительно).
- После `BOOT_COMPLETED` на Android 14/15 нельзя просто стартовать FGS (если он у тебя
  будет) — но `AlarmManager` и постинг уведомления из receiver разрешены.

## 4. `USE_FULL_SCREEN_INTENT` (опционально)

Нужен только если будильник при срабатывании на заблокированном экране должен сам
показать Activity поверх локскрина, а не просто уведомление.

- Манифест: `<uses-permission android:name="android.permission.USE_FULL_SCREEN_INTENT" />`.
- Уведомление: высокий канал (`IMPORTANCE_HIGH`), `setFullScreenIntent(pendingIntent, true)`,
  `setCategory(Notification.CATEGORY_ALARM)`, `setOngoing(true)`.
- Activity будильника: `setShowWhenLocked(true)` и `setTurnScreenOn(true)` (или атрибуты
  `android:showWhenLocked="true"` / `android:turnScreenOn="true"` в манифесте).
- Android 14+ (target 34+): разрешение автоматически даётся только приложениям
  звонков/будильников; пользователь может отключить.
  Проверка: `notificationManager.canUseFullScreenIntent()` (API 34+).
  Если `false` — открыть настройки:

```kotlin
val intent = Intent(
    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
    Uri.parse("package:$packageName"),
)
startActivity(intent)
```

- Если `false` и пользователь не дал доступ, уведомление всё равно покажется как обычное
  heads-up (при выданном `POST_NOTIFICATIONS`). Для тихих напоминаний календаря/трекера
  full-screen intent не нужен вообще.

## 5. Фоновый таймер и секундомер

Минимальный вариант без FGS:

- Таймер: Rust знает время окончания, Kotlin ставит один точный `AlarmManager`-алярм на конец.
  Пока приложение открыто, UI сам считает остаток от timestamp. При закрытом приложении
  в конце срабатывает receiver и показывает уведомление.
- Секундомер: пока приложение открыто — считает по `SystemClock.elapsedRealtime()`.
  В фоне без FGS не живёт (если нужно — см. ниже).

Если нужен постоянный тикающий таймер/секундомер в шторке при закрытом приложении:

- Манифест:

  ```xml
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />

  <service
      android:name=".TimerService"
      android:foregroundServiceType="specialUse"
      android:exported="false">
      <property
          android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
          android:value="countdown timer and stopwatch" />
  </service>
  ```

- Отдельного типа `timer` в Android нет; используется `specialUse`. В Google Play Console
  нужно будет описать этот use case при публикации.
- Запуск: `startForegroundService(intent)`, внутри сервиса:
  - API 34+: `startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)`;
  - API 33: `startForeground(id, notification)`.
- FGS нельзя стартовать из фона просто так (кроме исключений); запускай из видимой Activity
  по действию пользователя. Уведомление FGS всё равно требует `POST_NOTIFICATIONS`
  (и канал).
- Сервис держит CPU, пока работает; для TUI-таймера на 5 минут это допустимо, но батарею
  ест — поэтому проще вариант с одним exact alarm на конец.

## 6. Вибрация и звук

- `VIBRATE` — normal permission, ставится в манифест, runtime-запроса нет.
- API: `VibratorManager` (API 31+) → `getDefaultVibrator()`, `VibrationEffect.createOneShot(...)`;
  на API 33+ этого достаточно.
- Для «тихих» напоминаний канал создаётся с `setSound(null, null)` — звука не будет.
  Если когда-то понадобится звук будильника, отдельное разрешение на воспроизведение
  не нужно (медиафайл в `res/raw` или системный рингтон).
- `ACCESS_NOTIFICATION_POLICY` нужен только если хочешь менять режим «Не беспокоить» /
  обходить DND. Для будильника не обязателен.

## 7. Файлы, RON-конфиги, Rhai, «unix-подход»

### Приватная папка приложения — 0 разрешений

- `context.filesDir` → `/data/user/0/<package>/files`
- `context.getExternalFilesDir(null)` → `/storage/emulated/0/Android/data/<package>/files`
- `Context.cacheDir`, `noBackupFilesDir` — тоже без разрешений.
- Rust работает с ними напрямую через `std::fs`: Kotlin один раз передаёт путь строкой
  через UniFFI (или Rust получает его из JNI), дальше всё делает сам.
- Это лучший вариант для `.clock/alarm.conf`, заметок, RON, Rhai-скриптов, трекеров:
  никаких разрешений, никакого доступа других приложений.

### Пользовательская папка в общем хранилище — SAF, без разрешений

Если нужно, чтобы заметки/конфиги лежали в обычной папке на телефоне (видимой файловым
менеджером, редактором, Syncthing и т.п.):

- `Intent.ACTION_OPEN_DOCUMENT_TREE` — пользователь выбирает папку (например, `Documents/Tuion`).
- `ContentResolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION or FLAG_GRANT_WRITE_URI_PERMISSION)`
  — доступ сохраняется после перезагрузки.
- Работа через `ContentResolver` + `DocumentsContract` (`openFileDescriptor`, `openInputStream`,
  `openOutputStream`), либо через `androidx.documentfile` (`DocumentFile.fromTreeUri`), если
  добавишь зависимость.
- В манифесте **никаких** storage-разрешений не нужно.
- Для Rust можно передавать уже открытый файловый дескриптор (`ParcelFileDescriptor.detachFd()`
  / `FileDescriptor`) или читать/писать через Kotlin-обёртку; прямой путь `/storage/...`
  для SAF-URI недоступен.

### `MANAGE_EXTERNAL_STORAGE` — только если без него никак

- Спецдоступ «Все файлы» (API 30+): `Environment.isExternalStorageManager()`,
  `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`.
- Google Play режет такие приложения (разрешено в основном файловым менеджерам и бэкапам).
  Для TUION лучше не использовать.
- `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` на Android 13+ для этого бесполезны:
  `WRITE_EXTERNAL_STORAGE` вообще игнорируется с Android 11, а `READ_EXTERNAL_STORAGE`
  не даёт доступ к произвольным файлам.
- `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` — только для медиатеки
  (галерея/музыка), к текстовым файлам отношения не имеют.

### Rhai

- Rhai исполняется внутри Rust-процесса, поэтому **отдельных Android-разрешений у скриптов
  нет** — они получают только те возможности, которые ты сам пробросишь в движок.
- Если не объявлять `INTERNET`, у приложения вообще нет сетевого доступа — скрипты
  не смогут выйти в сеть даже случайно.
- Ограничивай файловые функции Rhai корнем папки приложения (или выбранной SAF-папкой),
  не давай произвольные абсолютные пути/шелл: на Android нет обычного `/bin/sh` и
  `std::process::Command` для системных команд всё равно не работает.
- Не используй Rhai для доступа к Android API напрямую — только через твои Rust-функции
  и UniFFI-мост.

## 8. Календарь

- Свой календарь-парсер в текстовых файлах — **0 разрешений**.
- Уведомление «за 10 минут до события» — это обычное уведомление + точный alarm:
  `POST_NOTIFICATIONS` + exact alarm permission + канал без звука.
- Системный календарь (`CalendarContract`):
  - `READ_CALENDAR`, `WRITE_CALENDAR` — dangerous/runtime, спрашивать через
    `requestPermissions`; нужны только если читаешь/пишешь события в календаре телефона.
  - Без разрешений можно только передать событие в приложение календаря через
    `Intent.ACTION_INSERT` с `CalendarContract.Events.CONTENT_URI` — пользователь сам
    подтвердит сохранение в системном календаре.
- Для TUION системный календарь не нужен, пока не появится импорт/экспорт.

## 9. Трекеры и датчики

- Ручные трекеры (чекбоксы/цифры/текст в файле) — **0 разрешений**.
- Если появится автоматика:
  - шаги/распознавание активности (`SensorManager`, `TYPE_STEP_COUNTER`,
    `ActivityRecognitionClient`) — `ACTIVITY_RECOGNITION` (dangerous, runtime, Android 10+);
  - пульс/телильные датчики — `BODY_SENSORS` (dangerous, runtime);
  - частота сенсоров > 200 Гц — `HIGH_SAMPLING_RATE_SENSORS` (normal);
  - Health Connect — отдельные health-разрешения и политика, сейчас не нужно.
- Вибрация для трекеров — только `VIBRATE` (см. выше).

## 10. Батарея и надёжность будильников

- Отдельного manifest-разрешения «не убивать процесс» нет.
- `AlarmManager.setAlarmClock()` + `USE_EXACT_ALARM`/`SCHEDULE_EXACT_ALARM` — штатный
  способ для будильника; на стоковом Android работает при убитом приложении и в Doze.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` / `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
  — специальный доступ, Google Play его ограничивает; в манифест не добавлять.
  Если на конкретном OEM будильники опаздывают, пусть пользователь вручную выставит
  «Батарея → Без ограничений» в настройках приложения.
- `SYSTEM_ALERT_WINDOW` («поверх других окон») не нужен — для экрана будильника
  используется full-screen intent, а не оверлей.

## 11. Кто что вызывает: Rust ↔ Kotlin

Android API (AlarmManager, NotificationManager, разрешения) — Java/Kotlin-классы, поэтому:

- **Rust**:
  - парсит `.clock/alarm.conf`, календарь, таймеры, трекеры, RON;
  - решает, какие срабатывания нужны и когда (`triggerAtMillis`), какой текст показать;
  - после срабатывания/перезагрузки пересчитывает следующее расписание;
  - работает с файлами в приватной папке (или с fd/путями, переданными из Kotlin).
- **Kotlin-клей** (тонкий, через UniFFI):
  - Activity запрашивает `POST_NOTIFICATIONS` и проверяет exact/FSI-доступ;
  - создаёт `NotificationChannel`;
  - ставит/снимает `AlarmManager`-алярмы по данным из Rust;
  - `BroadcastReceiver` на срабатывание/перезагрузку/смену времени вызывает Rust
    и показывает уведомление;
  - при необходимости открывает настройки разрешений (`Settings.ACTION_*`) и SAF-пикер.
- Если позже понадобится звать Android API прямо из Rust, те же классы вызываются через
  JNI (`jni` crate + `JavaVM` из `JNI_OnLoad` или `AndroidApp::vm_as_ptr()`), но для
  перечисленного выше Kotlin-клея через UniFFI достаточно и проще.

## Полезные ссылки

- Разрешения и запрос во время работы: <https://developer.android.com/training/permissions/requesting>
- Точные будильники: <https://developer.android.com/develop/background-work/services/alarms/schedule>
- Уведомления и `POST_NOTIFICATIONS`: <https://developer.android.com/develop/ui/views/notifications/notification-permission>
- Full-screen intent: <https://developer.android.com/develop/ui/views/notifications/time-sensitive>
- Фоновые сервисы и типы: <https://developer.android.com/develop/background-work/services/fgs/service-types>
- Хранилище и SAF: <https://developer.android.com/training/data-storage>
