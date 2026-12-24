import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.Properties
import org.gradle.api.file.DuplicatesStrategy

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Профили: debug (быстро) или release (полная оптимизация)
val buildProfile = project.findProperty("buildProfile")?.toString() ?: "debug"
val isRelease = buildProfile.equals("release", ignoreCase = true)
val appVariant = if (isRelease) "main-release" else "main"
val appVersion = rootProject.extra["appVersionName"] as String
val rootBuildsDir = rootProject.projectDir.resolve("builds")

// Определение платформы для именования архивов
val osName = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("win") -> "windows"
        it.contains("mac") -> "macos"
        else -> "linux"
    }
}
val osArch = System.getProperty("os.arch").lowercase().let {
    when {
        it.contains("aarch64") || it.contains("arm64") -> "arm64"
        it.contains("64") -> "x64"
        else -> it
    }
}
val platformName = "${osName}-${osArch}"

val driveDesktopSecret: String? = run {
    val props = Properties()
    val localProps = rootProject.file("local.properties")
    if (localProps.exists()) localProps.inputStream().use { props.load(it) }
    props.getProperty("DRIVE_DESKTOP_CLIENT_SECRET") ?: System.getenv("DRIVE_DESKTOP_CLIENT_SECRET")
}

tasks.withType<JavaExec>().configureEach {
    if (!driveDesktopSecret.isNullOrBlank()) {
        systemProperty("characternexus.drive.desktopSecret", driveDesktopSecret)
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
    implementation(libs.androidx.lifecycle.viewmodelCompose)
    implementation(libs.compose.material3)
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("net.java.dev.jna:jna-platform:5.14.0")
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        
        if (isRelease) {
            // Оптимизации для релиза
            freeCompilerArgs.add("-Xno-call-assertions")
            freeCompilerArgs.add("-Xno-receiver-assertions")
            freeCompilerArgs.add("-Xno-param-assertions")
        }
    }
}

compose.desktop {
    application {
        mainClass = "ru.quasaris.characternexus.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Deb)
            
            packageName = "Character Nexus"
            packageVersion = rootProject.extra["appVersion3Part"] as String
            vendor = "Quasaris"
            description = "Character Nexus Desktop Application"
            copyright = "© 2026 Quasaris"
            
            modules("jdk.unsupported")

            windows {
                iconFile.set(project.file("src/main/resources/icon.ico"))
            }

            linux {
                iconFile.set(project.file("src/main/resources/icon.png"))
            }
        }
        
        // JVM оптимизации
        val profileJvmArgs = if (isRelease) {
            listOf(
                "-Xms512m", "-Xmx2g",
                "-XX:+UseParallelGC",
                "-XX:+OptimizeStringConcat",
                "-Dportable=true"
            )
        } else {
            listOf("-Xms256m", "-Xmx512m", "-Ddebug=true")
        }
        
        jvmArgs += profileJvmArgs
        jvmArgs += listOf(
            "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED",
            "--add-exports=jdk.unsupported/sun.misc=ALL-UNNAMED"
        )
        if (!driveDesktopSecret.isNullOrBlank()) {
            jvmArgs += "-Dcharacternexus.drive.desktopSecret=$driveDesktopSecret"
        }

        buildTypes.release.proguard {
            isEnabled.set(false)
        }
    }
}

/*
 * Команды для Desktop:
 * 1. debug: ./gradlew :desktopApp:run -PbuildProfile=debug
 * 2. release 7z: ./gradlew :desktopApp:packagePortable7z -PbuildProfile=release
 */
tasks.register<Exec>("packagePortable7z") {
    group = "compose desktop"
    description = "Packages the portable application into a 7z archive (Release only)"

    enabled = isRelease
    dependsOn("createReleaseDistributable")

    val appDir = layout.buildDirectory.dir("compose/binaries/$appVariant/app").get().asFile
    val archiveFile = rootBuildsDir.resolve("portable-${platformName}-${buildProfile}-${appVersion}.7z")
    val sevenZipExe = if (System.getProperty("os.name").lowercase().contains("win")) {
        val bundled = File("C:/Program Files/7-Zip/7z.exe")
        if (bundled.isFile) bundled.absolutePath else "7z"
    } else {
        "7z"
    }

    inputs.dir(appDir)
    outputs.file(archiveFile)

    workingDir(appDir)
    commandLine(sevenZipExe, "a", "-t7z", "-mx=9", "-m0=lzma2", "-ms=on", "-mmt=on", archiveFile.absolutePath, "*")

    doFirst {
        archiveFile.delete()
    }
}

tasks.register<Copy>("copyPortableFolder") {
    group = "compose desktop"
    description = "Copies the portable application folder to builds"

    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    val folderName = "portable-${platformName}-${buildProfile}-${appVersion}"
    into(rootBuildsDir.resolve(folderName))
    
    from(layout.buildDirectory.dir("compose/binaries/$appVariant/app"))
    includeEmptyDirs = false

    // Привязываем строго к конкретному варианту
    if (isRelease) {
        dependsOn(tasks.matching { it.name == "createReleaseDistributable" })
    } else {
        dependsOn(tasks.matching { it.name == "createDistributable" })
    }
}

// Запускаем копирование в папку builds только при явном вызове создания distributable
// Убираем finalizedBy, который мог срабатывать слишком часто
