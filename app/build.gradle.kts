// AGP 9 compiles Kotlin natively (built-in Kotlin). The Kotlin Gradle plugin
// is only declared in the root build to pin the Kotlin compiler version.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.swifthome.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.swifthome.launcher"
        minSdk = 23
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0-beta"
    }

    buildTypes {
        release {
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

    // Only our own languages: drops dozens of unused library translations from the APK.
    androidResources {
        localeFilters += listOf("en", "es")
    }

    buildFeatures {
        viewBinding = false
        buildConfig = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.recyclerview)
    testImplementation(libs.junit)
}
