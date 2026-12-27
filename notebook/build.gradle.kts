import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
}

val releaseVersion = providers.gradleProperty("saveIdeasVersion").get()
version = releaseVersion

kotlin {
    android {
        namespace = "com.maek0s.saveideas.notebook"
        compileSdk = 36
        minSdk = 24
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }
    jvm("desktop") {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }
    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.foundation)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            api(libs.okio)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.okio.fakefilesystem)
        }
        named("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.maek0s.saveideas.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "SaveIdeas"
            packageVersion = releaseVersion
            description = "Cuaderno creativo para capturar ideas"
            vendor = "SaveIdeas"
            modules("java.sql", "jdk.unsupported")
            windows {
                iconFile.set(project.file("packaging/windows/saveideas.ico"))
                menuGroup = "SaveIdeas"
                shortcut = true
                upgradeUuid = "b9cbbd13-43b4-4bdb-b7a8-cda56dbf1704"
            }
        }
    }
}
