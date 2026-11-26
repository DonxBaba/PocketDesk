plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.pocketdesk"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.pocketdesk"
        minSdk = 34
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
    // Release-Signatur nur aus Umgebungsvariablen (nie im Repository): POCKETDESK_KEYSTORE, POCKETDESK_KEYSTORE_PASSWORD,
    // POCKETDESK_KEY_ALIAS, POCKETDESK_KEY_PASSWORD. Ohne sie entsteht eine unsignierte Release-APK.
    val ks = System.getenv("POCKETDESK_KEYSTORE")
    if (ks != null) {
        signingConfigs.create("release") {
            storeFile = file(ks)
            storePassword = System.getenv("POCKETDESK_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("POCKETDESK_KEY_ALIAS")
            keyPassword = System.getenv("POCKETDESK_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            // Kein R8/Minify: Die Root-Helfer (z. B. io.github.pocketdesk.TouchpadMain) werden per Klassenname
            // ueber app_process gestartet und duerfen nicht umbenannt oder entfernt werden.
            isMinifyEnabled = false
            isDebuggable = false
            if (ks != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    testImplementation("junit:junit:4.13.2")
}
