import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.baselineprofile)
}

// Klucz do podpisywania wydań leży poza repozytorium; keystore.properties podaje ścieżkę i hasła (patrz README).
// Bez tego pliku wydanie buduje się niepodpisane.
val keystoreProperties = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

// Wersja wydania. versionCode liczy się z niej (1.2.3 → 10203), tak samo jak aktualizator w aplikacji liczy go
// z tagu wydania, więc druga i trzecia liczba muszą zostać poniżej 100. -PappVersion podmienia wersję w teście aktualizatora
val appVersion = providers.gradleProperty("appVersion").getOrElse("0.25.0")
val appVersionCode = appVersion.split('.').map(String::toInt).let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }

android {
    namespace = "pl.vynox.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "pl.vynox.app"
        minSdk = 35
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
        // Adres listy wydań dla aktualizatora w aplikacji; pusty = bez sprawdzania (debug). Test na emulatorze z lokalnym
        // serwerem: -PupdateUrl=http://10.0.2.2:8000/releases (README, „Test aktualizatora”)
        buildConfigField("String", "UPDATE_URL", "\"${providers.gradleProperty("updateUrl").getOrElse("")}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProperties != null) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Publiczne repo z samymi wydaniami: prywatnego repo z kodem aplikacja bez logowania nie widzi
            buildConfigField("String", "UPDATE_URL", "\"https://api.github.com/repos/Jaroszeek/vynox-releases/releases?per_page=10\"")
            // R8: zmniejszanie i optymalizacja kodu oraz usuwanie nieużywanych zasobów
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // Lista języków dla systemowego wyboru języka aplikacji (Android 13+)
        generateLocaleConfig = true
    }
}

androidComponents {
    // Plugin profilu bazowego tworzy nonMinifiedRelease z ustawień release i wyłącza tylko stare isMinifyEnabled,
    // więc bez tego generator dostaje kod po R8 i profil ma nazwy klas, których nie zna build release
    finalizeDsl { android ->
        android.buildTypes.findByName("nonMinifiedRelease")?.optimization?.enable = false
        // Kopie release dla generatora profilu i pomiarów: bez aktualizatora, żeby jego okno nie zasłoniło ekranu
        android.buildTypes
            .matching { it.name.startsWith("nonMinified") || it.name.startsWith("benchmark") }
            .configureEach { buildConfigField("String", "UPDATE_URL", "\"\"") }
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.framework)
    implementation(libs.backdrop)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.hilt.android)
    implementation(libs.kyant.shapes)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    // Chromecast (Google Cast SDK): jedyny wyjątek od zakazu Play Services, uzgodniony dla Etapu 17
    implementation(libs.media3.cast)
    implementation(libs.media3.ui.compose)
    implementation(libs.newpipe.extractor)
    // Typy JSON z API NewPipe; w działającej aplikacji jest wersja, którą wnosi sam ekstraktor
    compileOnly(libs.nanojson)
    implementation(libs.okhttp)
    baselineProfile(project(":baselineprofile"))
    ksp(libs.androidx.room.compiler)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Testy migracji bazy na urządzeniu (MigrationTestHelper czyta schematy z app/schemas)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
