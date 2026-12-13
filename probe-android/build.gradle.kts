plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val probeVersionName = "0.0.3"
val probeVersionCode = 3

// Le fichier produit porte la version : improvedtv-sonde-0.0.3-debug.apk
base.archivesName.set("improvedtv-sonde-$probeVersionName")

android {
    namespace = "app.improvedtv.probe"
    // Compose 1.13 (BOM 2026.12) exige l'API 37.1 minimum.
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.improvedtv.probe"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = probeVersionCode
        versionName = probeVersionName
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    testImplementation(libs.kotlin.test.junit)
}
