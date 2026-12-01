import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import java.io.FileInputStream
import java.util.Properties

val keystorePropertiesFile: File = rootProject.file("keystore/keystore.properties")
val keystoreProperties = Properties()
keystoreProperties.load(FileInputStream(keystorePropertiesFile))

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.ksp) apply false
}

extra["jdkVersion"] = 21

extra["storeFile"] = keystoreProperties["storeFile"]
extra["storePassword"] = keystoreProperties["storePassword"]
extra["keyAlias"] = keystoreProperties["keyAlias"]
extra["keyPassword"] = keystoreProperties["keyPassword"]

tasks {
    register("clean", Delete::class) {
        delete(layout.buildDirectory)
        description = ""
    }
    withType<KotlinJvmCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }
}