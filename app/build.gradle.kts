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
        versionCode = 8
        versionName = "0.2.0"
    }
    // A debug build is a separate app (com.quickcut.app.debug), so installing it never replaces a release one.
    buildTypes { getByName("debug") { applicationIdSuffix = ".debug" } }
    // The release key: its settings come from the environment or from .env (git-ignored, see .env.example).
    val dotEnv = rootProject.file(".env").takeIf { it.exists() }?.readLines().orEmpty()
        .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && "=" in it }
        .associate { it.substringBefore("=").trim() to it.substringAfter("=").trim() }
    fun setting(name: String) = (System.getenv(name) ?: dotEnv[name])?.takeIf { it.isNotEmpty() }
    val storePassword = setting("QUICKCUT_STORE_PASSWORD")
    val keyAliasName = setting("QUICKCUT_KEY_ALIAS")
    if (storePassword != null && keyAliasName != null) {
        signingConfigs {
            create("release") {
                storeFile = rootProject.file(setting("QUICKCUT_KEYSTORE_FILE") ?: "keystore/quickcut.jks")
                this.storePassword = storePassword
                keyAlias = keyAliasName
                keyPassword = storePassword
            }
        }
        buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    } else if (gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }) {
        throw GradleException("Release signing is not set up: fill QUICKCUT_KEY_ALIAS and QUICKCUT_STORE_PASSWORD in .env (see .env.example).")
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
