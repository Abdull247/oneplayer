import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes -PsplitAbi to get one debug APK per ABI (plus a universal one); locally debug stays one fat APK.
val splitAbi = providers.gradleProperty("splitAbi").isPresent
val releaseRequested = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }

val RELEASE_ABIS = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
val DEBUG_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

android {
    namespace = "com.player1.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.player1.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            // Without -PsplitAbi the debug build stays one fat APK (splits and ndk.abiFilters cannot be combined)
            if (!splitAbi) {
                // x86_64 only for the WSA test device; x86 is never shipped
                ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
            }
        }
        release {
            // ABIs come from the splits below (one APK per ABI plus a universal one)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // One APK per ABI plus a universal one: always for release, and for debug when -PsplitAbi is set.
    splits {
        abi {
            isEnable = splitAbi || releaseRequested
            reset()
            // Release ships every ABI; debug keeps the test-device set (x86 is never shipped).
            include(*(if (releaseRequested) RELEASE_ABIS else DEBUG_ABIS).toTypedArray())
            isUniversalApk = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        // local.properties (machine-specific, uncommitted) holds an unescaped Windows sdk.dir
        disable += "PropertyEscape"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }
}

dependencies {
    // AndroidX Core & Lifecycle
    implementation("androidx.core:core-ktx:1.18.0")
    // System splash with the logo on API 24-36 (Theme.Player1.Starting)
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.activity:activity-compose:1.12.4")

    // Compose
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.9.8")

    // Material Components for XML styles support
    implementation("com.google.android.material:material:1.14.0")

    // Media3 (ExoPlayer)
    val media3Version = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    // Network streaming: adaptive (HLS, DASH) and RTSP sources
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3Version")
    // Software audio fallback (AC3/E-AC3/DTS/TrueHD/...), built against media3 1.9.0; see docs/FORMATS.md
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")

    // Biometric
    implementation("androidx.biometric:biometric:1.1.0")

    // Coil (Image Loading)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Haze (Frosted glass backdrop blur)
    implementation("dev.chrisbanes.haze:haze:1.7.2")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
