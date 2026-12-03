import java.io.FileInputStream
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    // AGP 9.0+ has built-in Kotlin support: applying
    // org.jetbrains.kotlin.android is now a hard error, so it is gone.
    id("org.jetbrains.kotlin.plugin.compose")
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

    lint {
        // The Compose BOM is pinned to 2024.09.00 (see dependencies), which has no
        // LocalResources. The Toast/getString calls flagged by this check run in
        // click callbacks, so it is disabled until the BOM is upgraded.
        disable += "LocalContextGetResourceValueCall"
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
        versionCode = 17
        versionName = "0.6.0-alpha"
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

// `kotlinOptions` was removed from the Kotlin Android plugin; configure the
// Kotlin compiler through the canonical `compilerOptions` API instead.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")

    // Track-A experiment (Kyant Backdrop): Compose 1.10+ requires AGP 9.1
    // and compileSdk 37 — this branch carries that toolchain upgrade.
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Kyant0 Backdrop — real backdrop blur + lens for Liquid Glass
    // (Apache-2.0, see THIRD_PARTY_NOTICES.md). Built against Compose
    // 1.10.3, which is why the BOM above had to move.
    implementation("io.github.kyant0:backdrop:1.0.6")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.airbnb.android:lottie-compose:6.7.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
