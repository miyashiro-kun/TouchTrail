plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Versi: GitHub Actions mengirim VERSION_NAME. Build lokal memakai BASE_VERSION.
val baseVersion = (project.findProperty("BASE_VERSION") as String?) ?: "1.0"
val appVersion = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: baseVersion
fun codeOf(v: String): Int {
    val p = v.split(".").map { it.toIntOrNull() ?: 0 }
    return p.getOrElse(0) { 0 } * 10000 + p.getOrElse(1) { 0 } * 100 + p.getOrElse(2) { 0 }
}

android {
    namespace = "com.ian.touchtrail"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ian.touchtrail"
        minSdk = 27
        targetSdk = 34
        versionCode = codeOf(appVersion)
        versionName = appVersion
        // GITHUB_REPOSITORY diisi otomatis oleh GitHub Actions; dipakai untuk "Cek update"
        buildConfigField("String", "REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")
    }

    buildFeatures { buildConfig = true }
    packaging { resources.excludes += "META-INF/versions/**" }

    // Tanda tangan tetap dari keystore (env diisi oleh GitHub Actions).
    val ksPath = System.getenv("KEYSTORE_PATH")
    val ksFile = ksPath?.let { file(it) }
    val hasKeystore = ksFile != null && ksFile.exists() && ksFile.length() > 0L
    if (hasKeystore) {
        signingConfigs {
            create("ci") {
                storeFile = ksFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            if (hasKeystore) signingConfig = signingConfigs.getByName("ci")
        }
        release {
            isMinifyEnabled = false   // jangan diaktifkan: Privileged.kt memakai refleksi ke Shizuku
            if (hasKeystore) signingConfig = signingConfigs.getByName("ci")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Lint tidak boleh menggagalkan build CI
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    // sertifikat X.509 untuk ADB
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
