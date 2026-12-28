plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures.compose = true
}

dependencies {
    implementation(project(":notebook"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okio.fakefilesystem)
    testImplementation(libs.mockwebserver)
    androidTestImplementation(kotlin("test-junit"))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
}
