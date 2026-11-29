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
        versionCode = 1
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The Android entry activity and platform implementations live in the shared KMP library.
dependencies {
    implementation(project(":mobile:composeApp"))
}
