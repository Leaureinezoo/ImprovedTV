import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    android {
        namespace = "app.improvedtv.core"
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()
        withHostTestBuilder {}
        // Tests sur appareil réel (SQLite et Keystore d'Android) : ./gradlew :core:connectedAndroidDeviceTest
        withDeviceTestBuilder {}.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    // Cible JVM : uniquement pour lancer les tests rapidement sous Linux.
    jvm()

    val xcf = XCFramework("ImprovedTVCore")
    // tvosX64 : simulateur des machines macOS Intel de GitHub (moins de pénurie que les machines à puce Apple).
    listOf(iosArm64(), iosSimulatorArm64(), tvosArm64(), tvosSimulatorArm64(), tvosX64()).forEach { target ->
        target.binaries.framework {
            baseName = "ImprovedTVCore"
            // Statique : rien à signer à part l'app elle-même (atvloadly re-signe l'app sans Mac).
            isStatic = true
            xcf.add(this)
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            // XtreamClient expose HttpClient dans son constructeur public.
            api(libs.ktor.client.core)
            implementation(libs.kotlinx.serialization.json)
            // Décodage des grandes listes en flux, sans texte complet ni arbre JSON en mémoire.
            implementation(libs.kotlinx.serialization.json.io)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.sqldelight.runtime)
            // Gestion à distance : PBKDF2, HKDF, AES-GCM identiques au WebCrypto de la page (fournisseur optimal par plateforme).
            implementation(libs.cryptography.core)
            implementation(libs.cryptography.provider.optimal)
            implementation(libs.cryptography.random)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.sqldelight.android.driver)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.sqldelight.sqlite.driver)
        }
        appleMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.sqldelight.native.driver)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.ext.junit)
            implementation(libs.kotlin.test.junit)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

sqldelight {
    databases {
        create("ImprovedTVDatabase") {
            packageName.set("app.improvedtv.core.db")
        }
    }
}

// Tas limité pour les tests JVM : proche des 256 Mo qu'Android accorde à l'app (détecte les excès de mémoire).
tasks.withType<Test>().configureEach {
    maxHeapSize = "320m"
}
