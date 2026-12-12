import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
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
            implementation("org.jetbrains.compose.foundation:foundation:1.10.3")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
            api("com.squareup.okio:okio:3.15.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
            implementation("com.squareup.okio:okio-fakefilesystem:3.15.0")
        }
        named("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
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
