import groovy.json.JsonSlurper
import java.net.URI
import java.util.Base64
import java.util.Properties
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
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

/** Writes `syncConfiguration`, which is null unless this is a personal build. */
abstract class GenerateSyncConfiguration : DefaultTask() {
    @get:Input
    abstract val personal: Property<Boolean>

    /** Empty in a normal build. It is not a single input file so that this task can explain that it is missing. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val configurationFile: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val value = if (personal.get()) personalConfiguration() else "null"
        outputDirectory.file("com/maek0s/saveideas/supabase/SyncConfiguration.kt").get().asFile
            .apply { parentFile.mkdirs() }
            .writeText(
                """
                package com.maek0s.saveideas.supabase

                /** Null in the public builds, which do not synchronize. */
                val syncConfiguration: SupabaseConfiguration? = $value

                """.trimIndent(),
            )
    }

    // The messages never quote the file: a wrong value may be a secret.
    private fun personalConfiguration(): String {
        val file = configurationFile.singleFile
        if (!file.isFile) throw GradleException("Falta sync.properties. Cópialo de sync.properties.example y rellénalo.")
        val properties = Properties().apply { file.reader().use(::load) }
        fun value(name: String) = properties.getProperty(name)?.trim()?.ifEmpty { null }
            ?: throw GradleException("Falta «$name» en sync.properties.")

        val url = value("url").removeSuffix("/")
        if (!isServer(url)) {
            throw GradleException("«url» de sync.properties debe ser como https://ejemplo.supabase.co.")
        }
        val key = value("publishableKey")
        // Quotes, for example, would hide a secret key from the next check.
        if (!Regex("[A-Za-z0-9._-]+").matches(key)) {
            throw GradleException("«publishableKey» de sync.properties tiene caracteres no válidos. Cópiala sin comillas ni espacios.")
        }
        if (key.startsWith("sb_secret_") || roleOf(key) == "service_role") {
            throw GradleException("«publishableKey» de sync.properties es una clave secreta. Usa la clave pública.")
        }
        return "SupabaseConfiguration(${literal(url)}, ${literal(key)})"
    }

    private fun isServer(url: String): Boolean = try {
        val address = URI(url)
        address.scheme == "https" && address.host != null && url == "https://${address.authority}" && address.userInfo == null
    } catch (_: Exception) {
        false
    }

    /** The role in a key with the old format, a JWT; null in any other key. */
    private fun roleOf(key: String): Any? = try {
        (JsonSlurper().parse(Base64.getUrlDecoder().decode(key.split(".")[1])) as Map<*, *>)["role"]
    } catch (_: Exception) {
        null
    }

    private fun literal(text: String) = text.map { "\\u%04x".format(it.code) }.joinToString("", "\"", "\"")
}

val generateSyncConfiguration = tasks.register<GenerateSyncConfiguration>("generateSyncConfiguration") {
    val personalSync = providers.gradleProperty("personalSync").orNull == "true"
    personal.set(personalSync)
    if (personalSync) configurationFile.from(rootProject.file("sync.properties"))
    outputDirectory.set(layout.buildDirectory.dir("generated/syncConfiguration"))
}

/** Writes `APP_VERSION`, which the settings show. */
abstract class GenerateAppVersion : DefaultTask() {
    @get:Input
    abstract val appVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        outputDirectory.file("com/maek0s/saveideas/ui/AppVersion.kt").get().asFile
            .apply { parentFile.mkdirs() }
            .writeText("package com.maek0s.saveideas.ui\n\ninternal const val APP_VERSION = \"${appVersion.get()}\"\n")
    }
}

val generateAppVersion = tasks.register<GenerateAppVersion>("generateAppVersion") {
    appVersion.set(releaseVersion)
    outputDirectory.set(layout.buildDirectory.dir("generated/appVersion"))
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            // The code that Android and Windows share because both run on Java.
            group("jvmCommon") {
                withCompilations { it.target.name == "android" }
                withJvm()
            }
        }
    }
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
        commonMain {
            kotlin.srcDir(generateAppVersion)
        }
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
        named("jvmCommonMain") {
            kotlin.srcDir(generateSyncConfiguration)
        }
        named("desktopTest") {
            dependencies {
                implementation(libs.mockwebserver)
                // Finds what to press by its text: positions change with the fonts of each system.
                implementation(libs.compose.ui.test.junit4)
            }
        }
        named("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.jna.platform)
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
