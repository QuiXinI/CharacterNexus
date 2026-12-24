package ru.quasaris.characternexus.util

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

actual fun supportsFileAssociations(): Boolean = true

actual fun areFileAssociationsEnabled(): Boolean = FileAssociationsRegistry.isEnabled()

actual fun setFileAssociationsEnabled(enabled: Boolean) {
    FileAssociationsRegistry.setEnabled(enabled)
}

/**
 * Registers/unregisters per-user file associations (HKCU\Software\Classes)
 * so Windows Explorer offers "Open with Character Nexus" for the app's formats.
 * Uses `reg import` with a .reg file because passing quoted commands via
 * `reg add /d` breaks on Windows command-line quoting.
 */
internal object FileAssociationsRegistry {

    private val EXTENSIONS = listOf("cb", "characterbook", "spellbook", "sb")
    private const val PROG_ID_BASE = "CharacterNexus"

    private val exePath: String?
        get() {
            System.getProperty("jpackage.app-path")?.let { prop ->
                val f = File(prop)
                if (f.isFile && !isJavaLauncher(f)) return f.absolutePath
            }
            val processCmd = try {
                ProcessHandle.current().info().command().orElse(null)
            } catch (e: Exception) {
                null
            }
            if (processCmd != null) {
                val f = File(processCmd)
                if (f.isFile && !isJavaLauncher(f)) return f.absolutePath
            }
            // Fallback: runtime/bin/java.exe -> <app root>/Character Nexus.exe
            val javaHome = File(System.getProperty("java.home"))
            listOfNotNull(javaHome.parentFile, javaHome.parentFile?.parentFile).forEach { dir ->
                val exe = File(dir, "Character Nexus.exe")
                if (exe.isFile) return exe.absolutePath
            }
            return null
        }

    private fun isJavaLauncher(file: File): Boolean {
        val name = file.name.lowercase()
        return name == "java.exe" || name == "javaw.exe"
    }

    fun isEnabled(): Boolean {
        return EXTENSIONS.all { ext ->
            val progId = "$PROG_ID_BASE.$ext"
            runReg(listOf("query", "HKCU\\Software\\Classes\\.$ext")) == 0 &&
                runReg(listOf("query", "HKCU\\Software\\Classes\\$progId\\shell\\open\\command")) == 0
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (enabled) register() else unregister()
    }

    private fun register() {
        val exe = exePath ?: run {
            System.err.println("FileAssociations: launcher executable not found, skipping registration")
            return
        }
        val content = StringBuilder("Windows Registry Editor Version 5.00\r\n\r\n")
        EXTENSIONS.forEach { ext ->
            val progId = "$PROG_ID_BASE.$ext"
            val command = "\"$exe\" \"%1\""
            content.appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\.$ext]")
            content.appendLine("@=\"${escapeReg(progId)}\"")
            content.appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\$progId]")
            content.appendLine("@=\"Character Nexus ${ext.uppercase()} File\"")
            content.appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\$progId\\DefaultIcon]")
            content.appendLine("@=\"${escapeReg("$exe,0")}\"")
            content.appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\$progId\\shell\\open\\command]")
            content.appendLine("@=\"${escapeReg(command)}\"")
            content.appendLine()
        }
        importReg(content.toString())
    }

    private fun unregister() {
        val content = StringBuilder("Windows Registry Editor Version 5.00\r\n\r\n")
        EXTENSIONS.forEach { ext ->
            val progId = "$PROG_ID_BASE.$ext"
            content.appendLine("[-HKEY_CURRENT_USER\\Software\\Classes\\.$ext]")
            content.appendLine("[-HKEY_CURRENT_USER\\Software\\Classes\\$progId]")
            content.appendLine()
        }
        importReg(content.toString())
    }

    private fun escapeReg(value: String): String {
        val sb = StringBuilder()
        for (c in value) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun importReg(content: String) {
        val tmp = try {
            Files.createTempFile("cn_assoc", ".reg").toFile()
        } catch (e: Exception) {
            return
        }
        try {
            val body = content.toByteArray(StandardCharsets.UTF_16LE)
            val withBom = ByteArray(body.size + 2)
            withBom[0] = 0xFF.toByte()
            withBom[1] = 0xFE.toByte()
            body.copyInto(withBom, 2)
            tmp.writeBytes(withBom)
            val code = runReg(listOf("import", tmp.absolutePath))
            if (code != 0) {
                System.err.println("FileAssociations: reg import failed with code $code")
            }
        } catch (e: Exception) {
            System.err.println("FileAssociations: reg import error: ${e.message}")
        } finally {
            tmp.delete()
        }
    }

    private fun runReg(args: List<String>): Int {
        return try {
            val process = ProcessBuilder(listOf("reg") + args)
                .redirectErrorStream(true)
                .start()
            process.inputStream.readBytes()
            process.waitFor()
        } catch (e: Exception) {
            -1
        }
    }
}
