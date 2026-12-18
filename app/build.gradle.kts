plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.quickcut.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.quickcut.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "0.0.6"
    }
    // The release key: its password comes from the environment (see release.sh), never from a file of the project.
    val storePassword = System.getenv("QUICKCUT_STORE_PASSWORD")
    if (storePassword != null) {
        signingConfigs {
            create("release") {
                storeFile = rootProject.file("keystore/quickcut.jks")
                this.storePassword = storePassword
                keyAlias = "scorciatoie"
                keyPassword = storePassword
            }
        }
        buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.biometric)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
}
