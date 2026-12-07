@file:OptIn(ExperimentalWasmJsInterop::class)

package ru.quasaris.characternexus

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import ru.quasaris.characternexus.util.byteArrayToUint8Array
import ru.quasaris.characternexus.util.uint8ArrayToByteArray
import kotlin.js.ExperimentalWasmJsInterop

class WasmPlatform: Platform {
    override val name: String = "Web with Kotlin/Wasm"
}

actual fun getPlatform(): Platform = WasmPlatform()

class PersistingSink(private val delegateSink: okio.Sink, private val onClosed: () -> Unit) : okio.Sink {
    override fun write(source: okio.Buffer, byteCount: Long) {
        delegateSink.write(source, byteCount)
    }
    override fun flush() {
        delegateSink.flush()
    }
    override fun timeout(): okio.Timeout {
        return delegateSink.timeout()
    }
    override fun close() {
        delegateSink.close()
        onClosed()
    }
}

class LocalStorageFileSystem(private val delegate: FileSystem = FakeFileSystem()) : FileSystem() {
    init {
        try {
            val ls = kotlinx.browser.window.localStorage
            println("LocalStorageFileSystem init: found ${ls.length} items in localStorage")
            for (i in 0 until ls.length) {
                val key = ls.key(i)
                if (key != null && key.startsWith("characternexus_fs_")) {
                    val pathStr = key.removePrefix("characternexus_fs_")
                    val content = ls.getItem(key) ?: continue
                    val path = pathStr.toPath()
                    val parent = path.parent
                    if (parent != null) {
                        try {
                            delegate.createDirectories(parent)
                        } catch (e: Exception) {
                            println("LocalStorageFileSystem: error creating directories for $path: ${e.message}")
                        }
                    }
                    try {
                        val bytes = if (content.startsWith("BASE64:")) {
                            val b64 = content.removePrefix("BASE64:")
                            uint8ArrayToByteArray(base64ToBytesJs(b64))
                        } else {
                            content.encodeToByteArray()
                        }
                        delegate.write(path) {
                            write(bytes)
                        }
                        println("LocalStorageFileSystem: restored file from localStorage -> $path (bytes: ${bytes.size})")
                    } catch (e: Exception) {
                        println("LocalStorageFileSystem: error writing restored file $path: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            println("LocalStorageFileSystem init error: ${e.message}")
            e.printStackTrace()
        }
    }

    private fun persist(path: Path) {
        try {
            if (delegate.exists(path) && delegate.metadataOrNull(path)?.isDirectory == false) {
                val bytes = delegate.read(path) { readByteArray() }
                val u8 = byteArrayToUint8Array(bytes)
                val base64 = bytesToBase64Js(u8)
                val key = "characternexus_fs_$path"
                kotlinx.browser.window.localStorage.setItem(key, "BASE64:$base64")
                println("LocalStorageFileSystem: persisted file -> $key (bytes: ${bytes.size})")
            }
        } catch (e: Exception) {
            println("LocalStorageFileSystem: failed to persist $path: ${e.message}")
            e.printStackTrace()
        }
    }

    private fun removePersist(path: Path) {
        try {
            val key = "characternexus_fs_$path"
            kotlinx.browser.window.localStorage.removeItem(key)
            println("LocalStorageFileSystem: removed persisted file -> $key")
        } catch (e: Exception) {
            println("LocalStorageFileSystem: failed to remove persist $path: ${e.message}")
        }
    }

    override fun canonicalize(path: Path): Path = delegate.canonicalize(path)
    override fun metadataOrNull(path: Path) = delegate.metadataOrNull(path)
    override fun list(path: Path): List<Path> = delegate.list(path)
    override fun listOrNull(path: Path): List<Path>? = delegate.listOrNull(path)
    override fun openReadOnly(file: Path) = delegate.openReadOnly(file)
    override fun openReadWrite(file: Path, mustCreate: Boolean, mustExist: Boolean) = delegate.openReadWrite(file, mustCreate, mustExist)
    override fun source(file: Path) = delegate.source(file)
    override fun sink(file: Path, mustExist: Boolean): okio.Sink {
        val sink = delegate.sink(file, mustExist)
        return PersistingSink(sink) { persist(file) }
    }
    override fun appendingSink(file: Path, mustExist: Boolean): okio.Sink {
        val sink = delegate.appendingSink(file, mustExist)
        return PersistingSink(sink) { persist(file) }
    }
    override fun atomicMove(source: Path, target: Path) {
        delegate.atomicMove(source, target)
        persist(target)
        removePersist(source)
    }
    override fun createDirectory(dir: Path, mustCreate: Boolean) {
        delegate.createDirectory(dir, mustCreate)
    }
    override fun createSymlink(source: Path, target: Path) {
        delegate.createSymlink(source, target)
    }
    override fun delete(path: Path, missingOk: Boolean) {
        delegate.delete(path, missingOk)
        removePersist(path)
    }
    override fun deleteRecursively(fileOrDirectory: Path, missingOk: Boolean) {
        try {
            val ls = kotlinx.browser.window.localStorage
            val pathStr = fileOrDirectory.toString()
            val keysToRemove = mutableListOf<String>()
            for (i in 0 until ls.length) {
                val key = ls.key(i)
                if (key != null && key.startsWith("characternexus_fs_")) {
                    val p = key.removePrefix("characternexus_fs_")
                    if (p.startsWith(pathStr)) {
                        keysToRemove.add(key)
                    }
                }
            }
            keysToRemove.forEach { ls.removeItem(it) }
            println("LocalStorageFileSystem: deleted recursively under $pathStr")
        } catch (e: Exception) {
            println("LocalStorageFileSystem: failed deleteRecursively persist $fileOrDirectory: ${e.message}")
        }
        delegate.deleteRecursively(fileOrDirectory, missingOk)
    }
}

@Suppress("UNUSED_PARAMETER")
private fun bytesToBase64Js(u8: JsAny): String =
    js("(() => { let binary = ''; const len = u8.length; for (let i = 0; i < len; i++) { binary += String.fromCharCode(u8[i]); } return btoa(binary); })()")

@Suppress("UNUSED_PARAMETER")
private fun base64ToBytesJs(b64: String): JsAny =
    js("(() => { const binary = atob(b64); const len = binary.length; const u8 = new Uint8Array(len); for (let i = 0; i < len; i++) { u8[i] = binary.charCodeAt(i); } return u8; })()")

private val _localStorageFileSystem = LocalStorageFileSystem().apply {
    try {
        createDirectories("/data".toPath(), mustCreate = false)
    } catch (_: Exception) {}
}

actual val platformFileSystem: FileSystem = _localStorageFileSystem

actual fun getAppDataDir(): Path = "/data".toPath()
actual fun getCacheDir(): Path = "/data/cache".toPath()

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.Default

actual fun <T> runBlockingPlatform(block: suspend CoroutineScope.() -> T): T {
    CoroutineScope(Dispatchers.Default).launch {
        block()
    }
    @Suppress("UNCHECKED_CAST")
    return Unit as T
}

actual val performanceClass: Int = 10

actual class PlatformContext

private var _platformContext = PlatformContext()
actual var platformContext: PlatformContext
    get() = _platformContext
    set(value) { _platformContext = value }

@Composable
actual fun ApplySystemBarEffects(color: Color, darkTheme: Boolean) {
    // No-op for Web
}

@Composable
actual fun getDynamicColorScheme(darkTheme: Boolean): ColorScheme? {
    return null
}
