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

class IndexedDbFileSystem(private val delegate: FileSystem = FakeFileSystem()) : FileSystem() {
    init {
        try {
            initIndexedDbJs(
                onRestored = { pathStr, u8 ->
                    try {
                        val path = pathStr.toPath()
                        val parent = path.parent
                        if (parent != null) {
                            try {
                                delegate.createDirectories(parent)
                            } catch (_: Throwable) {}
                        }
                        val bytes = uint8ArrayToByteArray(u8)
                        delegate.write(path) {
                            write(bytes)
                        }
                        println("IndexedDbFileSystem: restored file -> $path (bytes: ${bytes.size})")
                    } catch (e: Throwable) {
                        println("IndexedDbFileSystem: error writing restored file $pathStr: ${e.message}")
                    }
                },
                onComplete = {
                    println("IndexedDbFileSystem init completed")
                },
                onError = { err ->
                    println("IndexedDbFileSystem init error: $err")
                }
            )
        } catch (e: Throwable) {
            println("IndexedDbFileSystem init exception: ${e.message}")
            e.printStackTrace()
        }
    }

    private fun persist(path: Path) {
        try {
            if (delegate.exists(path) && delegate.metadataOrNull(path)?.isDirectory == false) {
                val bytes = delegate.read(path) { readByteArray() }
                val u8 = byteArrayToUint8Array(bytes)
                val key = "$path"
                saveFileIndexedDbJs(key, u8)
                println("IndexedDbFileSystem: persisted file -> $key (bytes: ${bytes.size})")
            }
        } catch (e: Throwable) {
            println("IndexedDbFileSystem: failed to persist $path: ${e.message}")
            e.printStackTrace()
        }
    }

    private fun removePersist(path: Path) {
        try {
            val key = "$path"
            deleteFileIndexedDbJs(key)
            println("IndexedDbFileSystem: removed persisted file -> $key")
        } catch (e: Throwable) {
            println("IndexedDbFileSystem: failed to remove persist $path: ${e.message}")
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
            val pathStr = fileOrDirectory.toString()
            deleteDirectoryIndexedDbJs(pathStr)
            println("IndexedDbFileSystem: deleted recursively under $pathStr")
        } catch (e: Throwable) {
            println("IndexedDbFileSystem: failed deleteRecursively persist $fileOrDirectory: ${e.message}")
        }
        delegate.deleteRecursively(fileOrDirectory, missingOk)
    }
}

@Suppress("UNUSED_PARAMETER")
private fun initIndexedDbJs(
    onRestored: (String, JsAny) -> Unit,
    onComplete: () -> Unit,
    onError: (String) -> Unit
): Unit = js("""
    (async () => {
        try {
            const request = indexedDB.open('CharacterNexusDB', 1);
            request.onupgradeneeded = (e) => {
                const db = e.target.result;
                if (!db.objectStoreNames.contains('files')) {
                    db.createObjectStore('files');
                }
            };
            request.onsuccess = async (e) => {
                const db = e.target.result;
                
                // Migrate from localStorage if needed
                try {
                    const keysToRemove = [];
                    for (let i = 0; i < localStorage.length; i++) {
                        const key = localStorage.key(i);
                        if (key && key.startsWith('characternexus_fs_')) {
                            const path = key.substring('characternexus_fs_'.length);
                            const content = localStorage.getItem(key);
                            if (content) {
                                let u8;
                                if (content.startsWith('BASE64:')) {
                                    const b64 = content.substring(7);
                                    const binary = atob(b64);
                                    u8 = new Uint8Array(binary.length);
                                    for (let j = 0; j < binary.length; j++) {
                                        u8[j] = binary.charCodeAt(j);
                                    }
                                } else {
                                    u8 = new TextEncoder().encode(content);
                                }
                                await new Promise((res, rej) => {
                                    const tx = db.transaction('files', 'readwrite');
                                    const store = tx.objectStore('files');
                                    const req = store.put(u8, path);
                                    req.onsuccess = () => res();
                                    req.onerror = () => rej(req.error);
                                });
                                keysToRemove.push(key);
                            }
                        }
                    }
                    keysToRemove.forEach(k => localStorage.removeItem(k));
                } catch (migrationErr) {
                    console.error("IndexedDB migration error:", migrationErr);
                }
                
                // Load all files from IndexedDB
                const tx = db.transaction('files', 'readonly');
                const store = tx.objectStore('files');
                const req = store.openCursor();
                
                req.onsuccess = (ev) => {
                    const cursor = ev.target.result;
                    if (cursor) {
                        try {
                            onRestored(cursor.key, cursor.value);
                        } catch (err) {
                            console.error("Error restoring file from IndexedDB:", cursor.key, err);
                        }
                        cursor.continue();
                    } else {
                        onComplete();
                    }
                };
                req.onerror = () => {
                    onError(req.error ? req.error.toString() : "Unknown error");
                };
            };
            request.onerror = (e) => {
                onError(e.target.error ? e.target.error.toString() : "Open DB error");
            };
        } catch (err) {
            onError(err.toString());
        }
    })()
""")

@Suppress("UNUSED_PARAMETER")
private fun saveFileIndexedDbJs(path: String, u8: JsAny): Unit = js("""
    (async () => {
        try {
            const request = indexedDB.open('CharacterNexusDB', 1);
            request.onsuccess = (e) => {
                const db = e.target.result;
                const tx = db.transaction('files', 'readwrite');
                const store = tx.objectStore('files');
                store.put(u8, path);
            };
        } catch (err) {
            console.error("Error saving to IndexedDB:", err);
        }
    })()
""")

@Suppress("UNUSED_PARAMETER")
private fun deleteFileIndexedDbJs(path: String): Unit = js("""
    (async () => {
        try {
            const request = indexedDB.open('CharacterNexusDB', 1);
            request.onsuccess = (e) => {
                const db = e.target.result;
                const tx = db.transaction('files', 'readwrite');
                const store = tx.objectStore('files');
                store.delete(path);
            };
        } catch (err) {
            console.error("Error deleting from IndexedDB:", err);
        }
    })()
""")

@Suppress("UNUSED_PARAMETER")
private fun deleteDirectoryIndexedDbJs(prefix: String): Unit = js("""
    (async () => {
        try {
            const request = indexedDB.open('CharacterNexusDB', 1);
            request.onsuccess = (e) => {
                const db = e.target.result;
                const tx = db.transaction('files', 'readwrite');
                const store = tx.objectStore('files');
                const req = store.openCursor();
                req.onsuccess = (ev) => {
                    const cursor = ev.target.result;
                    if (cursor) {
                        if (cursor.key.startsWith(prefix)) {
                            store.delete(cursor.key);
                        }
                        cursor.continue();
                    }
                };
            };
        } catch (err) {
            console.error("Error deleting directory from IndexedDB:", err);
        }
    })()
""")

private val _indexedDbFileSystem = IndexedDbFileSystem().apply {
    try {
        createDirectories("/data".toPath(), mustCreate = false)
    } catch (_: Throwable) {}
}

actual val platformFileSystem: FileSystem = _indexedDbFileSystem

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
