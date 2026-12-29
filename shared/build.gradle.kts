import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_compiler_config.conf"))
}

val appVersionName = rootProject.extra["appVersionName"] as String

val generateBuildConstants = tasks.register("generateBuildConstants") {
    val version = appVersionName
    inputs.property("appVersionName", version)
    val outputDir = layout.buildDirectory.dir("generated/buildConstants/kotlin/commonMain")
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("ru/quasaris/characternexus/generated/BuildConstants.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package ru.quasaris.characternexus.generated

            object BuildConstants {
                const val VERSION = "$version"
            }
            """.trimIndent()
        )
    }
}

val generateConditionsJson = tasks.register("generateConditionsJson") {
    val conditionsFile = project.file("src/commonMain/composeResources/files/Conditions.md")
    inputs.file(conditionsFile)
    val outputDir = layout.buildDirectory.dir("generated/conditions/resources")
    outputs.dir(outputDir)
    
    doLast {
        if (conditionsFile.exists()) {
            val content = conditionsFile.readText()
            val conditions = mutableListOf<String>()
            
            content.split(Regex("(^|\\n)##\\s+"))
                .filter { it.isNotBlank() }
                .forEach { section ->
                    val lines = section.trim().lines()
                    val name = lines.firstOrNull()?.trim()?.replace("\"", "\\\"") ?: ""
                    val description = lines.drop(1).joinToString("\\n").trim().replace("\"", "\\\"")
                    conditions.add("{\"name\":\"$name\",\"description\":\"$description\"}")
                }
            
            val json = "[${conditions.joinToString(",")}]"
            // Path must match the package-based structure expected by Compose Resources loader
            val file = outputDir.get().file("composeResources/characternexus.shared.generated.resources/files/conditions.json").asFile
            file.parentFile.mkdirs()
            file.writeText(json)
        }
    }
}

val generateWeaponMasteryJson = tasks.register("generateWeaponMasteryJson") {
    val weaponMasteryFile = project.file("src/commonMain/composeResources/files/WeaponMastery.md")
    inputs.file(weaponMasteryFile)
    val outputDir = layout.buildDirectory.dir("generated/weaponMastery/resources")
    outputs.dir(outputDir)
    
    doLast {
        if (weaponMasteryFile.exists()) {
            val content = weaponMasteryFile.readText()
            val masteries = mutableListOf<String>()
            
            content.split(Regex("(^|\\n)##\\s+"))
                .filter { it.isNotBlank() }
                .forEach { section ->
                    val lines = section.trim().lines()
                    val name = lines.firstOrNull()?.trim()?.replace("\"", "\\\"") ?: ""
                    val description = lines.drop(1).joinToString("\\n").trim().replace("\"", "\\\"")
                    masteries.add("{\"name\":\"$name\",\"description\":\"$description\"}")
                }
            
            val json = "[${masteries.joinToString(",")}]"
            val file = outputDir.get().file("composeResources/characternexus.shared.generated.resources/files/weaponmasteries.json").asFile
            file.parentFile.mkdirs()
            file.writeText(json)
        }
    }
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    
    jvm()
    
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }
    
    android {
       namespace = "ru.quasaris.characternexus.shared"
       compileSdk {
           version = release(37) {
               minorApiLevel = 1
           }
       }
       minSdk = libs.versions.android.minSdk.get().toInt()
    
       compilerOptions {
           jvmTarget = JvmTarget.JVM_11
       }
       androidResources {
           enable = true
       }
       withHostTest {
           isIncludeAndroidResources = true
       }
       withDeviceTestBuilder {
           sourceSetTreeName = "test"
       }.configure {
           instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
       }
    }
    
    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.palette)
            implementation(libs.androidx.window)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.mpfilepicker)
            implementation(libs.play.services.auth)
        }
        commonMain {
            kotlin.srcDir(generateBuildConstants)
            resources.srcDir(generateConditionsJson)
            resources.srcDir(generateWeaponMasteryJson)
            dependencies {
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons)
                implementation(libs.compose.ui)
                implementation(libs.compose.components.resources)
                implementation(libs.compose.uiToolingPreview)
                implementation(libs.androidx.lifecycle.viewmodelCompose)
                implementation(libs.androidx.lifecycle.runtimeCompose)
                implementation(libs.androidx.savedstate)
                implementation(libs.kotlinx.serialization.json)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
                implementation(libs.navigation.compose)
                implementation(libs.haze)
                implementation(libs.kotlinx.datetime)
                implementation(libs.okio)
                implementation(libs.okio.fakefilesystem)
                implementation(libs.coil.compose)
                implementation(libs.coil.network.ktor)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.json)
                implementation(libs.reorderable)
                implementation(libs.composeDnd)
            }
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.mpfilepicker)
            implementation(libs.oshi.core)
            implementation("net.java.dev.jna:jna:5.14.0")
            implementation("net.java.dev.jna:jna-platform:5.14.0")
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmTest.dependencies {
            implementation(libs.kotlinx.coroutinesSwing)
            implementation("org.jetbrains.compose.ui:ui-test-junit4-desktop:${libs.versions.composeMultiplatform.get()}")
        }
        jsMain.dependencies {
            implementation(libs.wrappers.browser)
        }
        wasmJsMain.dependencies {
            implementation(npm("fflate", "0.8.2"))
            implementation(libs.ktor.client.js)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}
