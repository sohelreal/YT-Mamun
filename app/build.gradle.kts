plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.adfreeyt"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.adfreeyt"
        minSdk = 24
        targetSdk = 34
        versionCode = 28
        versionName = "18.1"
    }

    buildTypes {
        release {
            // Optimised, non-debuggable build: much smoother than the debug APK
            isMinifyEnabled = true
            isShrinkResources = true
            // Signed with the debug key so the APK installs directly (no keystore needed)
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.media:media:1.7.0")
}
