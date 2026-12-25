plugins {
    id("com.android.application")
    kotlin("plugin.compose")
}

val releaseVersion = providers.gradleProperty("saveIdeasVersion").get()
val (major, minor, patch) = releaseVersion.split(".").map(String::toInt)
require(major in 1..255 && minor in 0..255 && patch in 0..255)

android {
    namespace = "com.maek0s.saveideas"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.maek0s.saveideas"
        minSdk = 24
        targetSdk = 36
        versionCode = major * 65536 + minor * 256 + patch
        versionName = releaseVersion
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures.compose = true
}

dependencies {
    implementation(project(":notebook"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
    testImplementation(kotlin("test-junit"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("com.squareup.okio:okio-fakefilesystem:3.15.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
