plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNum = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val releaseVersionCode = 1000 + buildNum

android {
    namespace = "com.sidd.winrareditor"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sidd.winrareditor"
        minSdk = 24
        targetSdk = 34
        versionCode = releaseVersionCode
        versionName = "1.1"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "siddhartha17"
            keyAlias = System.getenv("KEY_ALIAS") ?: "winrar_editor_sidd_key"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "siddhartha17"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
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
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("com.github.omicronapps:7-Zip-JBinding-4Android:Release-16.02-2.02")
    implementation("com.antonkarpenko:ffmpeg-kit-min-gpl:2.1.0")
}
