import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing secrets stay in ignored local.properties or the build environment.
val releaseProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun releaseSigningValue(property: String, environment: String): String? =
    System.getenv(environment)?.takeIf { it.isNotBlank() }
        ?: releaseProperties.getProperty(property)?.takeIf { it.isNotBlank() }

val releaseStoreFile = releaseSigningValue("release.storeFile", "LIGHTMETER_RELEASE_STORE_FILE")
val releaseStorePassword = releaseSigningValue("release.storePassword", "LIGHTMETER_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = releaseSigningValue("release.keyAlias", "LIGHTMETER_RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseSigningValue("release.keyPassword", "LIGHTMETER_RELEASE_KEY_PASSWORD")
val releaseSigningValues = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
val isReleaseSigningConfigured = releaseSigningValues.all { it != null }
val hasReleaseSigningValues = releaseSigningValues.any { it != null }

android {
    namespace = "com.lightmeter.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lightmeter.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 2000
        versionName = "2.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (isReleaseSigningConfigured) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (isReleaseSigningConfigured) signingConfig = signingConfigs.getByName("release")
        }
    }
}

val validateReleaseSigningConfiguration by tasks.registering {
    doLast {
        check(!hasReleaseSigningValues || isReleaseSigningConfigured) {
            "Release signing is incomplete. Set all four release.* properties or LIGHTMETER_RELEASE_* variables."
        }
        if (!isReleaseSigningConfigured) logger.lifecycle("Release signing is not configured; generating an unsigned APK.")
    }
}

tasks.matching { it.name == "packageRelease" }.configureEach {
    dependsOn(validateReleaseSigningConfiguration)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-ktx:1.9.3")

    val cameraxVersion = "1.4.2"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
}
