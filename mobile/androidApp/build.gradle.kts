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
    // release signing comes from ~/.gradle/gradle.properties (V77REMOTE_KEYSTORE*, CCPOCKET_KEYSTORE* still
    // accepted) — keys never live in the repo; on machines without them the release build falls back to unsigned
    fun prop(name: String): String? =
        providers.gradleProperty("V77REMOTE_$name").orNull ?: providers.gradleProperty("CCPOCKET_$name").orNull
    val releaseKeystore = prop("KEYSTORE")?.let(::File)
    if (releaseKeystore?.exists() == true) {
        signingConfigs.create("release") {
            storeFile = releaseKeystore
            storePassword = prop("KEYSTORE_PASSWORD")!!
            keyAlias = prop("KEY_ALIAS")!!
            keyPassword = prop("KEY_PASSWORD")!!
        }
        buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("release") }
    }
    // F-Droid rejects the Google-signed dependency metadata block in the APK/AAB
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Keep gradle.properties (read by F-Droid UpdateCheckData) in step with the computed versionCode.
providers.gradleProperty("appVersionCode").orNull?.let { declared ->
    val computed = android.defaultConfig.versionCode.toString()
    if (declared != computed) logger.warn("WARNING: gradle.properties appVersionCode=$declared but the build version gives $computed (bump gradle.properties for F-Droid)")
}

// The Android entry activity and platform implementations live in the shared KMP library.
dependencies {
    implementation(project(":mobile:composeApp"))
}
