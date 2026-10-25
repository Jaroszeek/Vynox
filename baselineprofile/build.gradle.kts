plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

// Generator profilu bazowego dla :app. Uruchamianie: .\gradlew.bat :app:generateBaselineProfile
// na podłączonym emulatorze lub telefonie z Androidem 13+ (bez roota), z internetem (Główna ładuje się z sieci).
android {
    namespace = "pl.vynox.baselineprofile"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 35
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.uiautomator)
}
