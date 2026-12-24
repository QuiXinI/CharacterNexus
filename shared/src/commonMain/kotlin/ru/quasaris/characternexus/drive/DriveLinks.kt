package ru.quasaris.characternexus.drive

object DriveLinks {
    const val LANDING_PAGE = "https://quixini.github.io/NexusHomepage/router.html"
    const val WEB_APP_BASE = "https://quixini.github.io/CharacterNexus/"
    const val CUSTOM_SCHEME = "characternexus"

    fun webShareUrl(target: DriveShareTarget): String {
        val params = mutableListOf("f" to target.fileId)
        target.resourceKey?.takeIf { it.isNotBlank() }?.let { params += "r" to it }
        target.characterName?.takeIf { it.isNotBlank() }?.let { params += "n" to it }
        return LANDING_PAGE + "?" + params.joinToString("&") { "${it.first}=${urlEncode(it.second)}" }
    }

    fun nativeDeepLink(target: DriveShareTarget): String {
        val params = mutableListOf("f" to target.fileId)
        target.resourceKey?.takeIf { it.isNotBlank() }?.let { params += "r" to it }
        target.characterName?.takeIf { it.isNotBlank() }?.let { params += "n" to it }
        return "characternexus://drive?" + params.joinToString("&") { "${it.first}=${urlEncode(it.second)}" }
    }

    fun webAppUrl(target: DriveShareTarget): String {
        val params = mutableListOf("f" to target.fileId)
        target.resourceKey?.takeIf { it.isNotBlank() }?.let { params += "r" to it }
        target.characterName?.takeIf { it.isNotBlank() }?.let { params += "n" to it }
        return WEB_APP_BASE + "?" + params.joinToString("&") { "${it.first}=${urlEncode(it.second)}" }
    }

    fun parse(input: String): DriveShareTarget? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("characternexus://")) {
            val query = trimmed.substringAfter('?', "")
            val params = parseQuery(query)
            val fileId = params["f"] ?: params["fileId"]
            return if (isValidFileId(fileId)) DriveShareTarget(fileId!!, params["r"]?.ifBlank { null }, params["n"]?.ifBlank { null }) else null
        }
        val query = trimmed.substringAfter('?', "")
        if ('?' in trimmed) {
            val params = parseQuery(query.substringBefore('#'))
            val fileId = params["f"] ?: params["shareFile"] ?: params["id"]
            if (isValidFileId(fileId)) {
                return DriveShareTarget(
                    fileId = fileId!!,
                    resourceKey = params["r"]?.ifBlank { null } ?: params["resourceKey"]?.ifBlank { null },
                    characterName = params["n"]?.ifBlank { null }
                )
            }
        }
        val drivePathMatch = Regex("""drive\.google\.com/file/d/([a-zA-Z0-9_-]{10,})""").find(trimmed)
        return drivePathMatch?.let { DriveShareTarget(it.groupValues[1]) }
    }

    private fun isValidFileId(value: String?): Boolean {
        return !value.isNullOrBlank() && value.length in 10..200 && value.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    }

    fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        query.split('&').forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val key = pair.substringBefore('=')
            val value = pair.substringAfter('=', "")
            result[urlDecode(key)] = urlDecode(value)
        }
        return result
    }
}

fun urlEncode(value: String): String {
    val safe = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_.~"
    val sb = StringBuilder()
    value.encodeToByteArray().forEach { b ->
        val c = b.toInt() and 0xFF
        if (c.toChar() in safe) {
            sb.append(c.toChar())
        } else {
            sb.append('%')
            sb.append(c.toString(16).uppercase().padStart(2, '0'))
        }
    }
    return sb.toString()
}

fun urlDecode(value: String): String {
    val bytes = mutableListOf<Byte>()
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '%' && i + 2 < value.length) {
            val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
            if (hex != null) {
                bytes.add(hex.toByte())
                i += 3
                continue
            }
        }
        if (c == '+') {
            bytes.add(' '.code.toByte())
        } else {
            val encoded = c.toString().encodeToByteArray()
            encoded.forEach { bytes.add(it) }
        }
        i++
    }
    return bytes.toByteArray().decodeToString()
}
