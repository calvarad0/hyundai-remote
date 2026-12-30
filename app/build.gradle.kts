import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The key that signs the published app stays out of Git. Without it, a release is built unsigned.
val signing = rootProject.file(".signing/signing.properties")

android {
    namespace = "dev.calvarado.tvremote"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.calvarado.tvremote"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    if (signing.exists()) {
        val properties = Properties().apply { signing.inputStream().use { load(it) } }
        val key = signingConfigs.create("release") {
            storeFile = signing.resolveSibling(properties.getProperty("storeFile"))
            storePassword = properties.getProperty("password")
            keyAlias = properties.getProperty("alias")
            keyPassword = storePassword
        }
        buildTypes.getByName("release") { signingConfig = key }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // Both come from Bouncy Castle's jars and are not needed at run time.
    packaging { resources.excludes += listOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/LICENSE*") }
}

dependencies {
    implementation(project(":protocol"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
}
