import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = "0.4.1"
val appVersionCode = 12

// Le fichier produit porte la version : improvedtv-0.2.0-release.apk
base.archivesName.set("improvedtv-$appVersionName")

// Clé définitive de la version distribuée, gardée hors du dépôt : ~/.improvedtv/signing.properties
// (storeFile, keyAlias, password), ou le fichier désigné par IMPROVEDTV_SIGNING. Sans elle (CI, autre machine), la
// version optimisée est signée avec la clé de débogage : elle ne peut alors pas remplacer l'app installée.
val releaseSigning: Properties? = run {
    val path = System.getenv("IMPROVEDTV_SIGNING") ?: "${System.getProperty("user.home")}/.improvedtv/signing.properties"
    val f = file(path)
    if (!f.exists()) return@run null
    Properties().apply {
        f.inputStream().use { load(it) }
        // Chemin de la clé relatif au dossier du fichier de réglages (ou absolu).
        setProperty("storeFile", f.parentFile.resolve(getProperty("storeFile")).path)
    }
}

android {
    namespace = "app.improvedtv"
    // Compose 1.13 (BOM 2026.12) exige l'API 37.1 minimum.
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.improvedtv"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        releaseSigning?.let { props ->
            create("release") {
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("password")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("password")
            }
        }
    }

    buildTypes {
        // Version à installer pour s'en servir : optimisée par R8 (Compose est bien plus fluide hors mode débogage),
        // signée avec la clé définitive si elle est présente. Fichier : improvedtv-<version>-release.apk
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseSigning != null) "release" else "debug")
        }
        // Version de débogage et des tests sur appareil : app distincte (app.improvedtv.debug), si bien que
        // ./gradlew :app-android:connectedDebugAndroidTest n'efface jamais l'app installée ni ses playlists.
        getByName("debug") {
            applicationIdSuffix = ".debug"
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.sqldelight.runtime)
    implementation(libs.kotlinx.coroutines.core)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    // Code QR de la gestion à distance (MIT).
    implementation(libs.qrcodegen)
    implementation(libs.tv.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.paging.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.sqldelight.sqlite.driver)
    testImplementation(libs.androidx.paging.testing)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.kotlin.test.junit)
    androidTestImplementation(libs.ktor.client.mock)
    debugImplementation(libs.compose.ui.test.manifest)
}
