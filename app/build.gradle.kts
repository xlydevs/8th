plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.parcelize")
}

// Versión: el CI la pasa desde el tag (-PappVersion=1.2.3); en local vale
// la de por defecto. versionCode sale de ella para que siempre crezca.
val appVersion: String = (project.findProperty("appVersion") as String?) ?: "1.0.2"
val appVersionCode: Int = appVersion.split(".").map { it.toIntOrNull() ?: 0 }
    .let { (it + listOf(0, 0, 0)).take(3) }
    .let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }

android {
    namespace = "com.xly.u_8th"
    compileSdk = 36

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }

    defaultConfig {
        applicationId = "com.xly.u_8th.v2"
        minSdk = 24
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        // Aviso de actualización: solo en release (una debug no puede
        // instalar encima la APK firmada). -PforceUpdateCheck para probarlo.
        buildConfigField("String", "UPDATE_REPO", "\"xlydevs/8th\"")
        buildConfigField(
            "boolean",
            "FORCE_UPDATE_CHECK",
            (project.findProperty("forceUpdateCheck") != null).toString(),
        )
    }

    // yt-dlp/ffmpeg traen binarios nativos (~60 MB por ABI): una APK por
    // arquitectura, solo móvil (arm64) y emulador (x86_64).
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    // youtubedl-android ejecuta python/ffmpeg desde nativeLibraryDir:
    // las .so tienen que extraerse al instalar.
    packaging {
        jniLibs.useLegacyPackaging = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    // Firma de release: las credenciales van en ~/.gradle/gradle.properties
    // o en variables de entorno con el mismo nombre (CI), nunca en el repo.
    // Sin keystore configurada, release sale sin firmar y debug sigue igual.
    fun signingSetting(name: String): String? =
        (project.findProperty(name) as String?) ?: System.getenv(name)

    signingConfigs {
        create("release") {
            signingSetting("EIGHTH_KEYSTORE_PATH")?.let { path ->
                storeFile = file(path)
                storePassword = signingSetting("EIGHTH_STORE_PASSWORD")
                keyAlias = signingSetting("EIGHTH_KEY_ALIAS")
                keyPassword = signingSetting("EIGHTH_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Firmar con la debug key publicaría la clave de depuración.
            if (signingSetting("EIGHTH_KEYSTORE_PATH") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.media3:media3-common:1.8.0")

    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.car.app:app:1.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    // aria2c: varias conexiones por canción (YouTube limita cada una).
    implementation("io.github.junkfood02.youtubedl-android:aria2c:0.18.1")

    testImplementation("junit:junit:4.13.2")
    // org.json real en los tests de JVM (el de Android es un stub).
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
