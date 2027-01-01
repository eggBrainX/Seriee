import java.io.FileInputStream
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("androidx.baselineprofile")
    id("com.google.devtools.ksp")
}

// Release signing credentials live in <root>/keystore.properties (git-ignored).
// See keystore.properties.example. Debug builds work without it; release builds
// stay unsigned until the file exists — create it once and back up both files.
val releasePropsFile = rootProject.file("keystore.properties")
val releaseProps = Properties().apply {
    if (releasePropsFile.exists()) {
        FileInputStream(releasePropsFile).use { load(it) }
    }
}
val hasReleaseSigning = releasePropsFile.exists() &&
    !releaseProps.getProperty("storeFile").isNullOrBlank()

android {
    namespace = "com.seriee.app"
    compileSdk = 37
    compileSdkMinor = 2

    lint {
        // Captures the pre-existing LocalContextGetResourceValueCall errors
        // (context.getString calls in click callbacks) so new occurrences
        // still fail lint. Regenerate with: ./gradlew updateLintBaseline
        baseline = file("lint-baseline.xml")
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            if (hasReleaseSigning) {
                keyAlias = releaseProps.getProperty("keyAlias")
                keyPassword = releaseProps.getProperty("keyPassword")
                storeFile = rootProject.file(releaseProps.getProperty("storeFile"))
                storePassword = releaseProps.getProperty("storePassword")
            }
        }
    }

    defaultConfig {
        // Renamed from the AI Studio default (com.aistudio.seriee.twvpmz) so the
        // package is owned by this project. This changes the installed app identity:
        // export a backup before installing 0.3.0 over an older build.
        applicationId = "com.seriee.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 26
        versionName = "0.8.3.2"

        // The app only ships English and Indonesian strings. Drop the dozens of
        // locales that appcompat/material bring in to shrink the APK.
        androidResources {
            localeFilters += listOf("en", "in")
        }
    }

    buildTypes {
        debug {
            // Use the shared debug.keystore when it is committed; otherwise fall
            // back to the default Android debug keystore (e.g. on CI).
            if (rootProject.file("debug.keystore").exists()) {
                signingConfig = signingConfigs.getByName("debugConfig")
            }
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Used by the baseline-profile generator (issue #93): the profile has to
        // be collected from the release code path, so this mirrors `release`
        // (R8 minify + resource shrinking, same proguard files) and only differs
        // in signing (debug key, so it installs anywhere). It is deliberately
        // NOT debuggable: AGP disables all optimizations and obfuscation for
        // debuggable builds, so a debuggable benchmark would profile code
        // release never ships (and AGP warns about exactly that). Profile
        // collection instead relies on <profileable> in
        // src/benchmark/AndroidManifest.xml, which AGP only merges into this
        // variant. Without isMinifyEnabled the proguardFiles below were inert.
        create("benchmark") {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Per-ABI release APKs (issue #489): the bundled ML Kit OCR native
    // library is ~39 MiB across four ABIs, so the universal APK is 45 MiB
    // while an arm64 phone needs only its own slice. Splits are gated
    // behind -Pseriee.abiSplits=true, which only the release workflow
    // passes, so debug/CI/benchmark builds stay single-APK and fast.
    // A universal APK is kept for anyone unsure which file to pick.
    // All splits share the base versionCode: distribution is direct
    // (GitHub), and same-version reinstall across ABIs stays possible.
    splits {
        abi {
            isEnable = providers.gradleProperty("seriee.abiSplits")
                .map { it.toBoolean() }.orElse(false).get()
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    // Writes the generated rules back into src/main so the profile ships with
    // the app and is reviewed like any other source file.
    baselineProfile {
        saveInSrc = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        // Expose versionCode/versionName to app code via BuildConfig.
        // Single source of truth: defaultConfig below — never hardcode
        // version fallbacks in Kotlin code.
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// Debug assemblies are named v<versionName>-debug.apk (e.g.
// v0.8.3.2-debug.apk) so a sideloaded test build is identifiable at a
// glance; release/benchmark outputs keep their AGP names.
androidComponents {
    onVariants { variant ->
        if (variant.buildType == "debug") {
            variant.outputs.forEach { output ->
                output.outputFileName.set("v${android.defaultConfig.versionName}-debug.apk")
            }
        }
    }
}

// `kotlinOptions` was removed from the Kotlin Android plugin; configure the
// Kotlin compiler through the canonical `compilerOptions` API instead.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Compose compiler metrics/reports are opt-in so normal and CI builds pay
// nothing for them: ./gradlew assembleDebug -Pseriee.composeMetrics=true
// writes build/compose-metrics and build/compose-reports for stability and
// recomposition audits.
val composeMetricsEnabled = providers.gradleProperty("seriee.composeMetrics")
    .map { it.toBoolean() }
    .orElse(false)
composeCompiler {
    if (composeMetricsEnabled.get()) {
        metricsDestination = layout.buildDirectory.dir("compose-metrics")
        reportsDestination = layout.buildDirectory.dir("compose-reports")
    }
}

dependencies {
    baselineProfile(project(":macrobenchmark"))

    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.biometric:biometric:1.4.0")
    // Aligned with Compose BOM 2026.12 (ui 1.13.1 pulls navigationevent
    // 1.1.0): activity 1.9.2 predates NavigationEventDispatcher support in
    // ComponentActivity/ComponentDialog, so a predictive-back gesture that
    // dismissed a dialog/sheet could remove the navigation input while the
    // system BackProgressAnimator was still delivering progress, crashing
    // with "This input is not added to any dispatcher" (2026-12-18 log).
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    // Declared explicitly: ~25 files import kotlinx.coroutines directly, so
    // this must not rely on the version arriving transitively via lifecycle.
    // Matches the version lifecycle 2.8.6 already resolves today (1.8.1).
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Typed decoding for network responses (Phase 3 of the tech-stack upgrade).
    // Persistence/backup JSON deliberately stays on org.json for byte-compatible formats.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    // Settings persistence (Task 5): Preferences DataStore behind a
    // synchronous SharedPreferences facade (see SettingsStore).
    implementation("androidx.datastore:datastore-preferences:1.3.0")

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // material-icons-extended stays despite its size: the app uses 82 distinct
    // icons across 19 files, most of them extended-only (CalendarMonth,
    // PushPin, HourglassTop, Storage, Key, Palette, Insights, ...), so
    // switching to material-icons-core would mean hand-maintaining ~70 copied
    // ImageVectors for identical visuals. R8 tree-shakes the unused icons out
    // of release builds; the cost is debug APK size and compile time only.
    // Revisit if the icon inventory ever shrinks to core-sized.
    implementation("androidx.compose.material:material-icons-extended")

    // Installs the baseline/startup profile on first run (faster cold start).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // EncryptedSharedPreferences for the API-key store (see SecretStore).
    // 1.1.0 is the minimum: 1.0.0 ships only the legacy MasterKeys helper,
    // the MasterKey.Builder API the store uses arrived in 1.1.0-alpha01.
    implementation("androidx.security:security-crypto:1.1.0")

    implementation("io.coil-kt:coil-compose:2.7.0")
    // Screenshot import OCR (issue #446): the BUNDLED ML Kit text
    // recognizer, not the Play-services variant. Bundled costs APK size
    // (native libs, split per ABI by the AAB) but works fully offline on
    // every device with no model download and no Play services
    // dependency — the image never leaves the device either way.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // CJK script models for poster titles (Japanese/Korean/Chinese):
    // bundled like Latin, so OCR stays offline with no model download.
    // Each script adds its own native libraries to the APK (per-ABI
    // splits keep the per-device cost to one architecture).
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    // QR encode/decode on-device (theme gallery #421, shared watchlists
    // #441, watch-together #448): ZXing core only for encode/decode;
    // CameraX powers the live scanner (CAMERA permission requested only
    // when Scan is tapped).
    implementation("com.google.zxing:core:3.6.0")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("com.airbnb.android:lottie-compose:6.7.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    // Hosts createComposeRule's ComponentActivity for semantics tests.
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
