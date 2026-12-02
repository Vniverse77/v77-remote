plugins {
    alias(libs.plugins.androidApplication)
}

// Reuse the shared app version consumed by the in-app About screen and release scripts.
evaluationDependsOn(":mobile:composeApp")
val appVersionName = project(":mobile:composeApp").extra["appVersionName"] as String

android {
    namespace = "dev.ccpocket.app"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    defaultConfig {
        applicationId = "com.vniverse77.v77remote"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        // 0.2.0 -> 200, 1.4.12 -> 10412: newer releases always install over older ones
        versionCode = appVersionName.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            .let { (it.getOrElse(0) { 0 } * 10000) + (it.getOrElse(1) { 0 } * 100) + it.getOrElse(2) { 0 } }.coerceAtLeast(1)
        versionName = appVersionName // single source of truth (see top); lockstep with iOS CFBundleShortVersionString
    }
    // Release signing comes ONLY from the environment (see docs/v77/android-signing.md): the key lives outside
    // the repo and outside every synced folder, and the password is never written to a file or a command line.
    // Without these variables a release build FAILS (see the guard below); it never falls back to the debug key.
    val releaseKeystore = System.getenv("V77_ANDROID_KEYSTORE")?.takeIf { it.isNotBlank() }?.let(::File)
    val releaseAlias = System.getenv("V77_ANDROID_KEY_ALIAS")?.takeIf { it.isNotBlank() }
    val releasePass = System.getenv("V77_ANDROID_KS_PASS")?.takeIf { it.isNotEmpty() }
    if (releaseKeystore?.exists() == true && releaseAlias != null && releasePass != null) {
        signingConfigs.create("release") {
            storeFile = releaseKeystore
            storePassword = releasePass
            keyAlias = releaseAlias
            keyPassword = releasePass // PKCS12: one password for store and key
        }
        buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("release") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// A release APK must be signed with the owner's key. Refuse to produce anything else (an unsigned or
// debug-signed "release" could never update, or be updated by, a properly signed one).
val releaseSigningReady = System.getenv("V77_ANDROID_KEYSTORE")?.let { File(it).exists() } == true &&
    !System.getenv("V77_ANDROID_KEY_ALIAS").isNullOrBlank() && !System.getenv("V77_ANDROID_KS_PASS").isNullOrEmpty()
tasks.configureEach {
    if (name == "validateSigningRelease" || name == "packageRelease") {
        doFirst {
            if (!releaseSigningReady) throw GradleException(
                "Release signing is not configured. Set V77_ANDROID_KEYSTORE (path to an existing .p12), " +
                    "V77_ANDROID_KEY_ALIAS and V77_ANDROID_KS_PASS, or use scripts/release-android.sh. " +
                    "Release builds never use the debug key. See docs/v77/android-signing.md.",
            )
        }
    }
}

// The Android entry activity and platform implementations live in the shared KMP library.
dependencies {
    implementation(project(":mobile:composeApp"))
}
