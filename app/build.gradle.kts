import java.io.File

plugins {
    id("com.android.application")
}

val rustDir = rootProject.layout.projectDirectory.dir("core")
val rustTargetDir = rustDir.dir("target")
val jniLibsDir = layout.buildDirectory.dir("generated/rustJniLibs")
val bindingsDir = layout.projectDirectory.dir("src/main/kotlin/generated")
val rustAbis = listOf("arm64-v8a", "x86_64")
val cargoPath = "${System.getProperty("user.home")}/.cargo/bin${File.pathSeparator}${System.getenv("PATH").orEmpty()}"
val ndkDir = androidComponents.sdkComponents.ndkDirectory

android {
    namespace = "game.deltaverge.tuion.rust"
    compileSdk = 37
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "game.deltaverge.tuion.rust"
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += rustAbis
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add(jniLibsDir.get().asFile.absolutePath)
        }
    }
}

dependencies {
    implementation("net.java.dev.jna:jna:5.19.1@aar")
}

val ndkPath = ndkDir.get().asFile.absolutePath

val buildRust =
    tasks.register<Exec>("buildRust") {
        group = "rust"
        description = "Builds the Rust library for Android ABIs."
        workingDir(rustDir.asFile)
        inputs.property("abis", rustAbis)
        inputs.files(
            fileTree(rustDir) {
                include("Cargo.toml", "Cargo.lock", "src/**")
            },
        )
        outputs.dir(jniLibsDir)
        environment("PATH", cargoPath)
        listOf("ANDROID_NDK_HOME", "ANDROID_NDK_ROOT", "ANDROID_NDK_PATH", "NDK_HOME", "ANDROID_NDK")
            .forEach { environment(it, ndkPath) }
        environment("CARGO_TARGET_DIR", rustTargetDir.asFile.absolutePath)
        commandLine(
            buildList {
                add("cargo")
                add("ndk")
                rustAbis.forEach {
                    add("-t")
                    add(it)
                }
                add("-P")
                add("33")
                add("-o")
                add(jniLibsDir.get().asFile.absolutePath)
                add("build")
                add("--release")
            },
        )
        doFirst {
            jniLibsDir.get().asFile.deleteRecursively()
        }
    }

val generateUniffiBindings =
    tasks.register<Exec>("generateUniffiBindings") {
        group = "rust"
        description = "Generates Kotlin bindings from the built Rust library."
        dependsOn(buildRust)
        workingDir(rustDir.asFile)
        inputs.file(rustTargetDir.file("aarch64-linux-android/release/liblogic.so"))
        inputs.file(rustDir.file("uniffi.toml"))
        outputs.dir(bindingsDir)
        environment("PATH", cargoPath)
        environment("CARGO_TARGET_DIR", rustTargetDir.asFile.absolutePath)
        commandLine(
            "cargo",
            "run",
            "--quiet",
            "--bin",
            "uniffi-bindgen",
            "--",
            "generate",
            "--language",
            "kotlin",
            "--no-format",
            "--out-dir",
            bindingsDir.asFile.absolutePath,
            rustTargetDir.file("aarch64-linux-android/release/liblogic.so").asFile.absolutePath,
        )
        doFirst {
            bindingsDir.asFile.deleteRecursively()
        }
    }

tasks.named("preBuild") {
    dependsOn(generateUniffiBindings)
}
