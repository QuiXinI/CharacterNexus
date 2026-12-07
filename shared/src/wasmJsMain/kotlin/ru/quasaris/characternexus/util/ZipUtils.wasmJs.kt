package ru.quasaris.characternexus.util

import kotlin.js.ExperimentalWasmJsInterop

@OptIn(ExperimentalWasmJsInterop::class)
actual object ZipUtils {
    actual fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        if (bytes.isEmpty()) {
            println("ZipUtils.wasmJs unzip: bytes are empty")
            return emptyMap()
        }
        return try {
            println("ZipUtils.wasmJs unzip: starting unzip of ${bytes.size} bytes")
            val result = mutableMapOf<String, ByteArray>()
            val jsZipBytes = byteArrayToUint8Array(bytes)
            val jsUnzipped = unzipSync(jsZipBytes)
            val keys = getJsObjectKeys(jsUnzipped)
            val count = getJsArrayLength(keys)
            println("ZipUtils.wasmJs unzip: found $count entries in zip")
            for (i in 0 until count) {
                val name = getJsArrayStringItem(keys, i)
                println("ZipUtils.wasmJs unzip entry: '$name'")
                if (!name.endsWith("/")) {
                    val uint8Data = getJsObjectProperty(jsUnzipped, name)
                    val dataBytes = uint8ArrayToByteArray(uint8Data)
                    result[name] = dataBytes
                    println("ZipUtils.wasmJs unzip extracted: '$name' (${dataBytes.size} bytes)")
                }
            }
            println("ZipUtils.wasmJs unzip completed successfully. Extracted ${result.size} files.")
            result
        } catch (e: Exception) {
            println("ZipUtils.wasmJs unzip error: ${e.message}")
            e.printStackTrace()
            emptyMap()
        }
    }

    actual fun zip(files: Map<String, ByteArray>): ByteArray {
        if (files.isEmpty()) return byteArrayOf()
        return try {
            println("ZipUtils.wasmJs zip: zipping ${files.size} files")
            val jsFilesObj = createJsObject()
            files.forEach { (name, data) ->
                val uint8Data = byteArrayToUint8Array(data)
                setJsObjectProperty(jsFilesObj, name, uint8Data)
            }
            val jsZipBytes = zipSync(jsFilesObj)
            val res = uint8ArrayToByteArray(jsZipBytes)
            println("ZipUtils.wasmJs zip completed: ${res.size} bytes")
            res
        } catch (e: Exception) {
            println("ZipUtils.wasmJs zip error: ${e.message}")
            e.printStackTrace()
            byteArrayOf()
        }
    }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun createJsObject(): JsAny = js("({})")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun setJsObjectProperty(obj: JsAny, key: String, value: JsAny) {
    js("obj[key] = value")
}

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun getJsObjectProperty(obj: JsAny, key: String): JsAny =
    js("obj[key]")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun getJsObjectKeys(obj: JsAny): JsAny =
    js("Object.keys(obj)")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun getJsArrayLength(arr: JsAny): Int =
    js("arr.length")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun getJsArrayStringItem(arr: JsAny, index: Int): String =
    js("arr[index]")

@OptIn(ExperimentalWasmJsInterop::class)
internal fun byteArrayToUint8Array(bytes: ByteArray): JsAny {
    val len = bytes.size
    val u8 = createUint8Array(len)
    for (i in 0 until len) {
        val intVal = bytes[i].toInt() and 0xFF
        setUint8Int(u8, i, intVal)
    }
    return u8
}

@OptIn(ExperimentalWasmJsInterop::class)
internal fun uint8ArrayToByteArray(u8: JsAny): ByteArray {
    val len = getUint8ArrayLength(u8)
    val bytes = ByteArray(len)
    for (i in 0 until len) {
        val intVal = getUint8AsInt(u8, i)
        bytes[i] = intVal.toByte()
    }
    return bytes
}

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
internal fun createUint8Array(size: Int): JsAny = js("new Uint8Array(size)")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
internal fun setUint8Int(u8: JsAny, index: Int, value: Int) {
    js("u8[index] = value")
}

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
internal fun getUint8AsInt(u8: JsAny, index: Int): Int = js("u8[index]")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
internal fun getUint8ArrayLength(u8: JsAny): Int = js("u8.length")
