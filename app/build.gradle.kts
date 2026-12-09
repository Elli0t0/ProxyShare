plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val versionMajor = (project.findProperty("VERSION_MAJOR") as? String)?.toInt() ?: 0
val versionMinor = (project.findProperty("VERSION_MINOR") as? String)?.toInt() ?: 0
val versionPatch = (project.findProperty("VERSION_PATCH") as? String)?.toInt() ?: 2
val appVersionName = "$versionMajor.$versionMinor.$versionPatch"
// versionCode comes from CI: -PVERSION_CODE=$GITHUB_RUN_NUMBER. Local builds use 1.
val appVersionCode = (project.findProperty("VERSION_CODE") as? String)?.toIntOrNull() ?: 1

android {
    namespace = "io.github.elli0t0.proxyshare"
    compileSdk = 36
    // Pinned so the Rust engine (cargo-ndk) and the Go datapath
    // (gomobile) build against the same NDK.
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "io.github.elli0t0.proxyshare"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // Persistent key for the APKs, so every later update installs
        // over the previous one. Values come from the workflow as env vars:
        // KEYSTORE_PATH / KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD, set
        // either from PROXYSHARE_* repo secrets, or from the one-time key
        // the workflow generates (uploaded as the proxyshare-signing-
        // keystore artifact) until those secrets exist. Never commit a
        // keystore or a password; this block only reads env vars.
        create("proxyshare") {
            val keystorePath = System.getenv("KEYSTORE_PATH")?.trim()
            val keystorePassword = System.getenv("KEYSTORE_PASSWORD")?.trim()
            val keyAliasVal = System.getenv("KEY_ALIAS")?.trim()
            val keyPasswordVal = System.getenv("KEY_PASSWORD")?.trim()
            if (!keystorePath.isNullOrEmpty() && !keystorePassword.isNullOrEmpty()
                && !keyAliasVal.isNullOrEmpty() && !keyPasswordVal.isNullOrEmpty()
            ) {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = keyAliasVal
                keyPassword = keyPasswordVal
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
            val persistentKey = signingConfigs.getByName("proxyshare")
            if (persistentKey.storeFile != null) {
                signingConfig = persistentKey
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val persistentKey = signingConfigs.getByName("proxyshare")
            if (persistentKey.storeFile != null) {
                signingConfig = persistentKey
            }
        }
    }

    androidResources {
        localeFilters += listOf("en")
    }

    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/*.kotlin_module",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xno-param-assertions")
        freeCompilerArgs.add("-Xno-call-assertions")
        freeCompilerArgs.add("-Xno-receiver-assertions")
    }
}

base {
    archivesName.set("ProxyShare-$appVersionName")
}

// Rust engine build (cargo-ndk). The engine is a Rust cdylib; these tasks
// build it into app/src/main/jniLibs before the Android build packages it.
// Debug builds arm64-v8a + x86_64 only, for speed; release builds all ABIs.
//
// --platform 26 (== minSdk): cargo-ndk defaults to platform 21, whose
// libandroid stub does NOT export android_setsocknetwork (API 23+). The
// linker then drops the libandroid DT_NEEDED and leaves an unresolvable
// undefined reference, so System.loadLibrary fails on the phone and the
// app crashes on open (0.1.6-0.1.7). Platform 26 makes the stub export
// the symbol, so the .so records the DT_NEEDED and loads.
//
// The cargo/cargo-ndk presence check runs inside the shell command itself:
// a doFirst { checkCargoToolchain() } call breaks the configuration cache,
// because the task action then references the build script object, which
// cannot be serialized ("cannot serialize Gradle script object references").
// A plain command line is just data, so it is cache-safe.
val cargoToolchainCheck = "command -v cargo >/dev/null 2>&1 || " +
    "{ echo 'cargo is not installed or not on PATH. Install the Rust toolchain from https://rustup.rs.' >&2; exit 1; }; " +
    "command -v cargo-ndk >/dev/null 2>&1 || " +
    "{ echo 'cargo-ndk is not installed or not on PATH. Install it with: cargo install cargo-ndk' >&2; exit 1; }; "

val cargoBuild = tasks.register<Exec>("cargoBuild") {
    description = "Build the Rust engine (debug, arm64-v8a + x86_64) into jniLibs."
    workingDir = rootProject.projectDir.resolve("rust")
    commandLine(
        "sh", "-c",
        cargoToolchainCheck +
            "exec cargo ndk --platform 26 -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build"
    )
}

val cargoBuildRelease = tasks.register<Exec>("cargoBuildRelease") {
    description = "Build the Rust engine (release, all ABIs) into jniLibs."
    workingDir = rootProject.projectDir.resolve("rust")
    commandLine(
        "sh", "-c",
        cargoToolchainCheck +
            "exec cargo ndk --platform 26 -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../app/src/main/jniLibs build --release"
    )
}

// Go datapath build (gomobile). The userspace datapath in /datapath
// (copied from shizzi, MIT; see THIRD_PARTY_NOTICES.md) is bound into
// an AAR that the app packages. Nothing calls it from Kotlin yet.
val datapathAar = layout.buildDirectory.file("gomobile/datapath.aar")
val gomobileBind by tasks.registering(Exec::class) {
    val goModule = rootProject.layout.projectDirectory.dir("datapath")
    val outputAar = datapathAar
    inputs.dir(goModule)
    outputs.file(outputAar)
    val goBin = File(System.getProperty("user.home"), "go/bin")
    environment("PATH", "${goBin.absolutePath}:${System.getenv("PATH")}")
    // AGP 9 has no android.ndkDirectory / android.sdkDirectory: CI
    // exports ANDROID_HOME and ANDROID_NDK_HOME (pinned NDK step).
    val androidHome = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: ""
    val ndkHome = System.getenv("ANDROID_NDK_HOME")
        ?: File(androidHome, "ndk/27.0.12077973").absolutePath
    environment("ANDROID_NDK_HOME", ndkHome)
    environment("ANDROID_HOME", androidHome)
    workingDir = goModule.asFile
    doFirst { outputAar.get().asFile.parentFile.mkdirs() }
    // Plain command line: keeps the configuration cache happy (see the
    // comment on cargoToolchainCheck in this file).
    commandLine(
        File(goBin, "gomobile").absolutePath, "bind",
        "-target=android/arm64,android/arm",
        "-androidapi", "26",
        "-o", outputAar.get().asFile.absolutePath, ".",
    )
}

// preDebugBuild / preReleaseBuild are registered by AGP only after the
// build script is evaluated, so tasks.named() throws at configuration time
// ("Task with name 'preDebugBuild' not found"). configureEach fires when
// the task is registered, whenever that happens.
tasks.configureEach {
    when (name) {
        "preBuild" -> dependsOn(gomobileBind)
        "preDebugBuild" -> dependsOn(cargoBuild)
        "preReleaseBuild" -> dependsOn(cargoBuildRelease)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // For repeatOnLifecycle in the Logs screen (1 s engine-log refresh
    // only while visible): it lives in lifecycle-runtime-ktx, which
    // lifecycle-runtime-compose does NOT bring in transitively.
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // QR codes on the Connect page (0.6.5): the pure-Java ZXing core,
    // no Android or camera code.
    implementation(libs.zxing.core)
    // Userspace datapath (0.7.4): the Go module in /datapath, bound
    // into this AAR by gomobileBind above. Not called from Kotlin yet.
    // builtBy: without the producer edge, AGP resolves the missing
    // AAR at task-graph time and fails (path is null).
    implementation(files(datapathAar).builtBy(gomobileBind))
    // Shizuku user service for Hotspot Mode (0.7.5): binder API,
    // provider, and hidden-API exemption helper for the shell process.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
    testImplementation(libs.junit)
    // Test-only: the real org.json, so parseLatestRelease can run on
    // the JVM (android.jar's org.json is a stub in unit tests).
    testImplementation(libs.org.json)
}
