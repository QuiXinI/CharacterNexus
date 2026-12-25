package ru.quasaris.characternexus.util

import ru.quasaris.characternexus.backend.ExternalFileImportHub
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

/**
 * Forwards files opened via file associations ("Open with" / double click) into
 * the already running desktop instance over a loopback-only socket.
 */
object SingleInstanceRelay {

    private const val HOST = "127.0.0.1"
    private const val PORT = 47183
    private const val MAGIC = "CHARACTER_NEXUS_IMPORT_V1"

    private val serverStarted = AtomicBoolean(false)

    /**
     * If another instance is listening and [args] contain real files, sends the
     * file paths to that instance and returns true (caller should exit without
     * opening a window).
     */
    private fun isLinkArg(value: String): Boolean {
        return value.startsWith("characternexus://") || value.startsWith("https://quixini.github.io/NexusHomepage/router.html")
    }

    fun forwardIfRunning(args: Array<String>): Boolean {
        val files = args.map { File(it) }.filter { it.isFile }
        val links = args.filter { isLinkArg(it) }
        if (files.isEmpty() && links.isEmpty()) return false

        return try {
            Socket().use { socket ->
                socket.connect(java.net.InetSocketAddress(HOST, PORT), 600)
                socket.soTimeout = 2000
                val writer = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
                writer.appendLine(MAGIC)
                files.forEach { writer.appendLine(it.absolutePath) }
                links.forEach { writer.appendLine(it) }
                writer.flush()
                socket.shutdownOutput()

                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                reader.readLine() == "OK"
            }
        } catch (e: Exception) {
            false
        }
    }

    fun startListening() {
        if (!serverStarted.compareAndSet(false, true)) return

        val serverSocket = try {
            ServerSocket(PORT, 16, InetAddress.getByName(HOST))
        } catch (e: Exception) {
            System.err.println("SingleInstanceRelay: could not bind port $PORT: ${e.message}")
            serverStarted.set(false)
            return
        }

        val thread = Thread({
            try {
                while (!serverSocket.isClosed) {
                    val client = try {
                        serverSocket.accept()
                    } catch (e: Exception) {
                        break
                    }
                    handleClient(client)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, "SingleInstanceRelay")
        thread.isDaemon = true
        thread.start()
    }

    private fun handleClient(client: Socket) {
        try {
            client.use { socket ->
                socket.soTimeout = 5000
                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                val firstLine = reader.readLine() ?: return
                if (firstLine != MAGIC) return

                val paths = mutableListOf<String>()
                var line: String? = reader.readLine()
                while (line != null && paths.size < 500) {
                    if (line.isNotBlank() && line.length < 32768) paths.add(line.trim())
                    line = try {
                        reader.readLine()
                    } catch (e: SocketTimeoutException) {
                        null
                    }
                }

                socket.getOutputStream().bufferedWriter(Charsets.UTF_8).apply {
                    appendLine("OK")
                    flush()
                }

                bringWindowToFront()
                paths.filter { isLinkArg(it) }.forEach { link ->
                    ru.quasaris.characternexus.drive.DriveLinkHub.submit(link)
                }
                paths.filterNot { isLinkArg(it) }.map { File(it) }.filter { it.isFile }.forEach { file ->
                    try {
                        val bytes = file.readBytes()
                        ExternalFileImportHub.submit(file.name, bytes)
                    } catch (e: Exception) {
                        e.printStackTrace()
                        ExternalFileImportHub.reportError("Не удалось прочитать файл \"${file.name}\": ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun bringWindowToFront() {
        SwingUtilities.invokeLater {
            try {
                java.awt.Window.getWindows().forEach { window ->
                    if (window is java.awt.Frame) {
                        if (window.state == java.awt.Frame.ICONIFIED) window.state = java.awt.Frame.NORMAL
                        window.isVisible = true
                    }
                    window.toFront()
                    window.requestFocus()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
