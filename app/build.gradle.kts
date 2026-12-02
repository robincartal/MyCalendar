plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.robincartal.mycalendar"
    // Plateforme 36 installée sur ce PC (pas de 35) : on compile avec la 36, la cible reste 35 comme prévu dans le plan.
    compileSdk = 36

    defaultConfig {
        applicationId = "com.robincartal.mycalendar"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        release {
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
    buildFeatures {
        compose = true
    }
}

// Nom des APK : mycalendar-debug.apk (et non app-debug.apk), comme les autres applis.
base {
    archivesName.set("mycalendar")
}

// Après chaque construction, l'APK est copié dans C:/Perso/Projets/apk, en remplaçant le précédent.
val apkShelf = rootProject.file("../apk")
listOf("Debug", "Release").forEach { name ->
    val type = name.lowercase()
    val copy = tasks.register<Copy>("copy${name}ApkToShelf") {
        from(layout.buildDirectory.dir("outputs/apk/$type")) { include("*.apk") }
        into(apkShelf)
    }
    tasks.matching { it.name == "assemble$name" }.configureEach { finalizedBy(copy) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    testImplementation("junit:junit:4.13.2")
}
