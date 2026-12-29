# UniFFI functions

Rust компилируется в cdylib

- android - .so
- macos - .dylib
- windows - .dll
такую нативную библиотеку читает kotlin

UniFFI-bindgen - читает скомпелированную библиотеку и возвращает .kt с обёртками

Kotlin - подключает сгенерированный .kt

- нужен JNA
- чтобы собрать .so

## Как выглядит код

### В rust

- `uniffi::setup_scaffolding!();` — кладётся один раз в корне src/lib.rs (в proc-macro
подходе).Если у тебя старый UDL-вариант, там вместо этого `uniffi::include_scaffolding!("имя_крейта")`;.
- `# [uniffi::export]` на функции — экспортирует её в Kotlin.
- `# [uniffi::Record]` на структуре — превращает её в data class Command(...) в
Kotlin
- `# [uniffi::Error]` — превращает enum в исключение/ошибку на стороне Kotlin.
- `# [uniffi::export(callback_interface)]` на trait — генерирует интерфейс в Kotlin
(interface HostUi), чтобы Rust мог вызывать методы Kotlin, а не только наоборот

```
uniffi::setup_scaffolding!();

#[derive(Debug, uniffi::Error)]
pub enum AppError {
    Failed { reason: String },
}

#[derive(uniffi::Record)]
pub struct Command {
    pub title: String,
    pub payload: String,
}

// Интерфейс, который реализует Kotlin и отдаёт в Rust.
#[uniffi::export(callback_interface)]
pub trait HostUi: Send + Sync {
    fn execute(&self, cmd: Command);
}

// Точка входа: Kotlin запускает её, а дальше Rust сам диктует, что делать.
#[uniffi::export]
pub fn run_brain(host: Box<dyn HostUi>) -> Result<(), AppError> {
    host.execute(Command {
        title: "DRAW_TEXT".into(),
        payload: "Привет из Rust".into(),
    });
    Ok(())
}
```

### В kotlin

```
class KotlinHost : HostUi {
    override fun execute(cmd: Command) {
        println("${cmd.title}: ${cmd.payload}")
    }
}

fun main() {
    runBrain(KotlinHost())
}
```

## Как проверить что всё работает

`cargo build` - соберётся в `your_crate_name.so/.dylib/.dll`

## Как сгенерить .so

`./gradlew :app:generateUniffiBindings` с корня проекта
