plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ugoki2d.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ugoki2d.app"
        minSdk = 24
        targetSdk = 34
        // CI supplies monotonically increasing release versions; keep usable local defaults.
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 5
        versionName = providers.gradleProperty("versionName").orNull ?: "0.5.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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
}
