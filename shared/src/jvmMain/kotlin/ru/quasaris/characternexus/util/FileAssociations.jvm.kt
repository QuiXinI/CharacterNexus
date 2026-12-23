package ru.quasaris.characternexus.util

actual fun supportsFileAssociations(): Boolean = true

actual fun areFileAssociationsEnabled(): Boolean = FileAssociationsRegistry.isEnabled()

actual fun setFileAssociationsEnabled(enabled: Boolean) {
    FileAssociationsRegistry.setEnabled(enabled)
}

/**
 * Registers/unregisters per-user file associations (HKCU\Software\Classes)
 * so Windows Explorer offers "Open with Character Nexus" for the app's formats.
 */
internal object FileAssociationsRegistry {

    private val EXTENSIONS = listOf("cb", "characterbook", "spellbook", "sb")
    private const val PROG_ID_BASE = "CharacterNexus"

    private val exePath: String?
        get() {
            System.getProperty("jpackage.app-path")?.let { return it }
            return try {
                ProcessHandle.current().info().command().orElse(null)
            } catch (e: Exception) {
                null
            }
        }

    fun isEnabled(): Boolean {
        return try {
            runReg("query", "HKCU\\Software\\Classes\\.cb") == 0
        } catch (e: Exception) {
            false
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (enabled) register() else unregister()
    }

    private fun register() {
        val exe = exePath ?: return
        EXTENSIONS.forEach { ext ->
            val progId = "$PROG_ID_BASE.$ext"
            val command = "\"$exe\" \"%1\""
            runReg("add", "HKCU\\Software\\Classes\\.$ext", "/ve", "/t", "REG_SZ", "/d", progId, "/f")
            runReg("add", "HKCU\\Software\\Classes\\$progId", "/ve", "/t", "REG_SZ", "/d", "Character Nexus ${ext.uppercase()} File", "/f")
            runReg("add", "HKCU\\Software\\Classes\\$progId\\shell\\open\\command", "/ve", "/t", "REG_SZ", "/d", command, "/f")
        }
    }

    private fun unregister() {
        EXTENSIONS.forEach { ext ->
            val progId = "$PROG_ID_BASE.$ext"
            runReg("delete", "HKCU\\Software\\Classes\\.$ext", "/f")
            runReg("delete", "HKCU\\Software\\Classes\\$progId", "/f")
        }
    }

    private fun runReg(vararg args: String): Int {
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
