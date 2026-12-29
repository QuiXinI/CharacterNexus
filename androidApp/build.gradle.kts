import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.baselineProfile)
}

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_compiler_config.conf"))
}

baselineProfile {
    saveInSrc = true
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        // Базовые настройки для всех сборок
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

// Настройка оптимизаций Kotlin компилятора в зависимости от таска
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    val isRelease = name.contains("Release", ignoreCase = true)
    
    compilerOptions {
        if (isRelease) {
            // Включаем оптимизации для релизной сборки
            freeCompilerArgs.add("-Xno-call-assertions")
            freeCompilerArgs.add("-Xno-receiver-assertions")
            freeCompilerArgs.add("-Xno-param-assertions")
        }
    }
}
dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.okio)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
    baselineProfile(project(":baselineprofile"))

    androidTestImplementation(libs.androidx.testExt.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.junit)
    androidTestUtil(libs.androidx.test.services)
}

android {
    namespace = "ru.quasaris.characternexus"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ru.quasaris.characternexus"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = rootProject.extra["appVersionCode"] as Int
        versionName = rootProject.extra["appVersionName"] as String
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["useTestStorageService"] = "false"
    }
    testOptions {
        animationsDisabled = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    signingConfigs {
        getByName("debug") {
            val ciKeystorePath = System.getenv("CI_DEBUG_KEYSTORE_PATH")
            if (!ciKeystorePath.isNullOrBlank()) {
                storeFile = file(ciKeystorePath)
                System.getenv("KEYSTORE_PASSWORD")?.let { storePassword = it }
                System.getenv("KEY_ALIAS")?.let { keyAlias = it }
                System.getenv("KEY_PASSWORD")?.let { keyPassword = it }
            }
        }
    }
    buildTypes {
        /*
         * debug:
         * Минимальные оптимизации для быстрой разработки.
         */
        getByName("debug") {
            isMinifyEnabled = false
        }

        /*
         * release:
         * Полная оптимизация (R8) для конечного пользователя.
         */
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

androidComponents {
    onVariants { variant ->
        val variantName = variant.name
        val versionName = rootProject.extra["appVersionName"] as String
        val buildsDir = rootProject.projectDir.resolve("builds")
        val taskName = variantName.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        val copyTask = tasks.register<Copy>("copy${taskName}ApkToBuilds") {
            from(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK))
            into(buildsDir)
            include("**/*.apk")
            rename { fileName ->
                if (fileName.endsWith(".apk")) {
                    "${variantName}-${versionName}.apk"
                } else {
                    fileName
                }
            }
            eachFile {
                path = name // flatten directory structure
            }
            includeEmptyDirs = false
        }

        // Use a more robust way to hook into the assemble task
        tasks.matching { it.name == "assemble$taskName" }.configureEach {
            finalizedBy(copyTask)
        }
    }
}