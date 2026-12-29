# Logic — Android на Kotlin + бизнес-логика на Rust

Каркас приложения, где Kotlin — тонкая прослойка (UI, Android API), а вся логика живёт в Rust.
Мост между ними генерирует [UniFFI](https://mozilla.github.io/uniffi-rs/): писать JNI вручную не нужно.

## Как это устроено

```
rust/                     Rust-крейт logic (cdylib)
  src/lib.rs              бизнес-логика: #[uniffi::export] pub fn add(...)
  src/bin/uniffi-bindgen.rs  генератор Kotlin-обёрток
  uniffi.toml             package и имя нативной библиотеки для Kotlin
app/                      Android-приложение (Kotlin, без UI-библиотек)
  src/main/java/.../MainActivity.kt   тонкий UI, вызывает add() из Rust
  build.gradle.kts        сборка Rust + генерация обёрток + упаковка .so
```

Одна команда `./gradlew :app:assembleDebug` (или Run в Android Studio):

1. `cargo ndk` собирает `liblogic.so` под `arm64-v8a` (устройства) и `x86_64` (эмулятор).
2. `uniffi-bindgen` генерирует Kotlin в `app/build/generated/uniffi/main/kotlin/.../logic.kt`.
3. Kotlin-код приложения компилируется вместе с этой обёрткой, `.so` кладутся в APK.

В `MainActivity.kt` вызов выглядит просто:

```kotlin
import com.example.tuion.rust.add

val sum = add(2uL, 2uL) // 4uL
```

## Что нужно один раз поставить

- Rust (rustup) и цели: `rustup target add aarch64-linux-android x86_64-linux-android`
- `cargo install cargo-ndk`
- Android SDK: platform 37, NDK `30.0.16248370`, build-tools 36+ (ставятся через SDK Manager)
- JDK 17+

Пути к cargo Gradle добавляет сам (`~/.cargo/bin`). NDK берётся из `ndkVersion` в `app/build.gradle.kts`.
Если версия NDK у вас другая — поменяйте `ndkVersion` и `cargo ndk -P 33` при необходимости.

## Команды

| Команда | Что делает |
|---|---|
| `./gradlew :app:assembleDebug` | Собрать debug APK: `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:installDebug` | Собрать и установить на подключённое устройство/эмулятор |
| `./gradlew :app:buildRust` | Только собрать Rust под Android |
| `./gradlew :app:generateUniffiBindings` | Перегенерировать Kotlin-обёртку (при необходимости пересобрав Rust) |
| `cd rust && cargo test` | Тесты Rust на компьютере (без Android) |

Rust всегда собирается в `--release`; для debug APK это тоже подходит и ускоряет запуск.

## Как добавить свою логику

1. Пишете функцию в `rust/src/lib.rs`:

```rust
#[uniffi::export]
pub fn greet(name: String) -> String {
    format!("Привет, {name}!")
}
```

2. Пересобираете приложение. В пакете `com.example.tuion.rust` появляется `greet(name: String): String`.
3. Вызываете её из Kotlin как обычную функцию.

UniFFI сам переводит типы: `String`, `bool`, `u32` → `UInt`, `u64` → `ULong`, `i64` → `Long`,
`Vec<T>` → `List<T>`, `Option<T>` → `T?`, `Result<T, E>` → исключение в Kotlin.

- Своя структура: `#[derive(uniffi::Record)] pub struct User { pub name: String }`.
- Свой enum: `#[derive(uniffi::Enum)] pub enum Status { Ok, Failed(String) }`.
- Объект с методами и состоянием (`&self` + внутренняя синхронизация; объект живёт в `Arc`):

```rust
use std::sync::atomic::{AtomicU64, Ordering};

#[derive(uniffi::Object)]
pub struct Counter { value: AtomicU64 }

#[uniffi::export]
impl Counter {
    #[uniffi::constructor]
    pub fn new() -> Self { Self { value: AtomicU64::new(0) } }
    pub fn inc(&self) -> u64 { self.value.fetch_add(1, Ordering::Relaxed) + 1 }
}
```

  В Kotlin: `val c = Counter(); c.inc()`.
- Ошибки: `Result<T, E>`, где `E` — enum с `#[derive(Debug, uniffi::Error)]` и `Display` (удобно через `thiserror::Error`); в Kotlin это исключение (`try/catch`).
- Асинхронность, callbacks, трейты и многое другое поддерживаются UniFFI; синтаксис смотрите в
  [документации UniFFI](https://mozilla.github.io/uniffi-rs/latest/proc_macro/index.html).

Rust-зависимости добавляются как обычно: `cargo add <crate>` в `rust/`, затем пересборка.
Для сетевых запросов из Rust понадобится `<uses-permission android:name="android.permission.INTERNET"/>`
в `AndroidManifest.xml`.

## Что поменять под себя

- **Название и package**: `namespace`/`applicationId` в `app/build.gradle.kts`, пакет и путь `MainActivity.kt`,
  `rootProject.name` в `settings.gradle.kts`, `app_name` в `strings.xml`. Пакет генерируемых обёрток —
  `package_name` в `rust/uniffi.toml` (и импорт в `MainActivity.kt`).
- **Имя Rust-крейта / библиотеки**: `name` в `rust/Cargo.toml`, `cdylib_name` в `rust/uniffi.toml`,
  путь `liblogic.so` в `app/build.gradle.kts`.
- **ABI**: список `rustAbis` в `app/build.gradle.kts` + `rustup target add` для нужных целей.
  `armeabi-v7a` → `armv7-linux-androideabi`, `x86` → `i686-linux-android`.
- **UI**: сейчас это один экран на `android.app.Activity` и XML — намеренно без лишних зависимостей.
  Можно подключить Compose/Material и вызывать те же функции из `com.example.tuion.rust`.
- **JNA**: `net.java.dev.jna:jna:5.19.1@aar` в `app/build.gradle.kts` нужен сгенерированной обёртке.
  Версию JNA можно обновлять независимо от UniFFI.

## Если что-то не собирается

- `cargo: command not found` / `cargo-ndk: command not found` — установите Rust и `cargo-ndk`, либо
  проверьте, что cargo лежит в `~/.cargo/bin` (Gradle добавляет этот путь сам).
- `can't find crate for core` / `rustup target install ...` — выполните `rustup target add` для обеих целей.
- Ошибка NDK — проверьте, что установлен ровно `30.0.16248370` (или поправьте `ndkVersion`).
- Ошибка `UniFFI API checksum mismatch` — кто-то оставил старые сгенерированные файлы: `./gradlew clean`.
- После изменения Rust-кода достаточно снова нажать Run / `assembleDebug`: Gradle сам пересоберёт `.so`
  и перегенерирует обёртку (за счёт input/output-зависимостей задач).
