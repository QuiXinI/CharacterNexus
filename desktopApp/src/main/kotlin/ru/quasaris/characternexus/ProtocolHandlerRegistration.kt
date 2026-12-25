package ru.quasaris.characternexus

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

internal object ProtocolHandlerRegistration {
    private const val SCHEME = "characternexus"

    fun ensureRegistered() {
        try {
            val os = System.getProperty("os.name").lowercase()
            when {
                os.contains("win") -> registerWindows()
                os.contains("linux") -> registerLinux()
            }
        } catch (t: Throwable) {
            System.err.println("Protocol registration skipped: ${t.message}")
        }
    }

    private fun launcherExecutable(): String? {
        System.getProperty("jpackage.app-path")?.let { path ->
            val f = File(path)
            if (f.isFile) return f.absolutePath
        }
        val cmd = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull()
        if (cmd != null) {
            val f = File(cmd)
            val isJava = f.name.lowercase().let { it == "java.exe" || it == "javaw.exe" || it == "java" }
            if (f.isFile && !isJava) return f.absolutePath
        }
        return null
    }

    private fun registerWindows() {
        val exe = launcherExecutable() ?: return
        val existing = runRegQuery("HKCU\\Software\\Classes\\$SCHEME\\shell\\open\\command")
        val expected = "\"$exe\" \"%1\""
        if (existing.contains(expected)) return

        val reg = buildString {
            appendLine("Windows Registry Editor Version 5.00\r")
            appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\$SCHEME]\r")
            appendLine("@=\"URL:Character Nexus Protocol\"\r")
            appendLine("\"URL Protocol\"=\"\"\r")
            appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\$SCHEME\\DefaultIcon]\r")
            appendLine("@=\"${escapeReg("$exe,0")}\"\r")
            appendLine("[HKEY_CURRENT_USER\\Software\\Classes\\$SCHEME\\shell\\open\\command]\r")
            appendLine("@=\"${escapeReg(expected)}\"\r")
        }
        val tmp = Files.createTempFile("cn_protocol", ".reg").toFile()
        try {
            val body = reg.toByteArray(StandardCharsets.UTF_16LE)
            val withBom = ByteArray(body.size + 2)
            withBom[0] = 0xFF.toByte()
            withBom[1] = 0xFE.toByte()
            body.copyInto(withBom, 2)
            tmp.writeBytes(withBom)
            ProcessBuilder("reg", "import", tmp.absolutePath).start().waitFor()
        } finally {
            tmp.delete()
        }
    }

    private fun registerLinux() {
        val exe = launcherExecutable() ?: return
        val appsDir = File(System.getProperty("user.home"), ".local/share/applications")
        appsDir.mkdirs()
        val desktopFile = File(appsDir, "characternexus.desktop")
        val content = """
            [Desktop Entry]
            Type=Application
            Name=Character Nexus
            Exec="$exe" %u
            Terminal=false
            NoDisplay=true
            MimeType=x-scheme-handler/$SCHEME;
        """.trimIndent() + "\n"
        if (!desktopFile.exists() || desktopFile.readText() != content) {
            desktopFile.writeText(content)
            runCatching { ProcessBuilder("xdg-mime", "default", desktopFile.name, "x-scheme-handler/$SCHEME").start().waitFor() }
            runCatching { ProcessBuilder("update-desktop-database", appsDir.absolutePath).start().waitFor() }
        }
    }

    private fun escapeReg(value: String): String = buildString {
        value.forEach { c ->
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                else -> append(c)
            }
        }
    }

    private fun runRegQuery(key: String): String {
        return runCatching {
            val p = ProcessBuilder("reg", "query", key).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out
        }.getOrDefault("")
    }
}
