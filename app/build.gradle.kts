import java.util.Properties

plugins {
    id("com.android.application")
}

// Clave permanente de firma: vive FUERA del repositorio (~/.android-keys). Sin ella no se pueden
// publicar actualizaciones que los teléfonos acepten.
val signingProps = Properties().apply {
    val f = file(System.getProperty("user.home") + "/.android-keys/juegotcg.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.juegotcg.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.juegotcg.app"
        minSdk = 30
        targetSdk = 36
        versionCode = 7
        versionName = "0.7"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Dirección del servidor por defecto (se puede cambiar en la pantalla de inicio de sesión).
        buildConfigField("String", "SERVIDOR", "\"https://tcg.fundicionjoseromero.com\"")
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        create("permanente") {
            if (signingProps.isNotEmpty()) {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (signingProps.isNotEmpty()) "permanente" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
