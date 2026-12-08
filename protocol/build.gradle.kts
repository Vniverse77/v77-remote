plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    jvmToolchain(17)
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    jvm()
    android {
        namespace = "dev.ccpocket.protocol"
        compileSdk = libs.versions.androidCompileSdk.get().toInt()
        minSdk = libs.versions.androidMinSdk.get().toInt()
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64()
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask { enabled = false }
        }
        nodejs()
    }
    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        val nonWasmMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.cryptography.core)
            }
        }
        jvmMain.get().dependsOn(nonWasmMain)
        androidMain.get().dependsOn(nonWasmMain)
        iosMain.get().dependsOn(nonWasmMain)
        // cryptography-kotlin needs a platform provider per target (no `-optimal` umbrella at 0.4.0).
        jvmMain.dependencies { implementation(libs.cryptography.provider.jdk) }
        androidMain.dependencies { implementation(libs.cryptography.provider.jdk) }
        iosMain.dependencies { implementation(libs.cryptography.provider.openssl3.prebuilt) }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
