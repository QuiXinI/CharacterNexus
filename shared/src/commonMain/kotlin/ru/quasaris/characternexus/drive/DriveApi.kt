package ru.quasaris.characternexus.drive

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import ru.quasaris.characternexus.util.log
import kotlin.random.Random

class DriveApiException(
    val statusCode: Int,
    val errorCode: String? = null,
    override val message: String
) : Exception(message)

class DriveConflictRaceException(message: String) : Exception(message)

class DriveAuthRequiredException(message: String = "Требуется вход в Google Drive") : Exception(message)

class DriveApi(
    private val tokenProvider: suspend (forceRefresh: Boolean) -> String?,
    private val httpClient: HttpClient = defaultHttpClient()
) {
    companion object {
        private const val FILE_FIELDS =
            "id,name,mimeType,trashed,version,modifiedTime,headRevisionId,resourceKey,properties,webViewLink,capabilities(canEdit,canShare),owners(emailAddress),permissions(id,type,role)"
        private const val PROP_KIND_QUERY = "properties has { key='cnKind' and value='character-v1' }"

        fun defaultHttpClient(): HttpClient = HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 60_000
                connectTimeoutMillis = 20_000
                socketTimeoutMillis = 60_000
            }
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val requestMutex = Mutex()
    private var accountEmail: String? = null

    suspend fun getAccessToken(forceRefresh: Boolean = false): String {
        return tokenProvider(forceRefresh) ?: throw DriveAuthRequiredException()
    }

    suspend fun getAccountInfo(): DriveAccountInfo {
        val info = fetchDriveAccountInfo(getAccessToken())
        accountEmail = info.email
        return info
    }

    suspend fun getFile(fileId: String, resourceKey: String? = null): DriveRemoteFile {
        val response = executeJsonWithRetry(resourceKey = resourceKey) { token ->
            httpClient.get("https://www.googleapis.com/drive/v3/files/$fileId") {
                header(HttpHeaders.Authorization, "Bearer $token")
                parameter("fields", FILE_FIELDS)
                parameter("supportsAllDrives", "true")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
            }
        }
        return parseFile(response)
    }

    suspend fun findSyncFolder(): String? {
        val query = "name='${escapeQueryValue(SYNC_FOLDER_NAME)}' and mimeType='$DRIVE_FOLDER_MIME' and trashed=false"
        val response = executeJsonWithRetry { token ->
            httpClient.get("https://www.googleapis.com/drive/v3/files") {
                header(HttpHeaders.Authorization, "Bearer $token")
                parameter("q", query)
                parameter("spaces", "drive")
                parameter("pageSize", 10)
                parameter("fields", "files(id,name,resourceKey),nextPageToken")
            }
        }
        val files = response["files"]?.jsonArray ?: return null
        return files.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
    }

    suspend fun findOrCreateSyncFolder(): String {
        findSyncFolder()?.let { return it }
        val metadata = buildJsonObject {
            put("name", SYNC_FOLDER_NAME)
            put("mimeType", DRIVE_FOLDER_MIME)
            put("properties", buildJsonObject { put(PROP_KIND, KIND_FOLDER) })
        }
        val created = executeJsonWithRetry { token ->
            httpClient.post("https://www.googleapis.com/drive/v3/files") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(metadata.toString())
                parameter("fields", "id,name,resourceKey")
            }
        }
        return created["id"]?.jsonPrimitive?.contentOrNull ?: throw DriveApiException(500, message = "Не удалось создать папку синхронизации")
    }

    suspend fun listSyncCharacterFiles(folderId: String): List<DriveRemoteFile> {
        val query = "'${escapeQueryValue(folderId)}' in parents and trashed=false and $PROP_KIND_QUERY"
        val items = mutableListOf<DriveRemoteFile>()
        var pageToken: String? = null
        do {
            val currentPage = pageToken
            val response = executeJsonWithRetry { token ->
                httpClient.get("https://www.googleapis.com/drive/v3/files") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    parameter("q", query)
                    parameter("spaces", "drive")
                    parameter("pageSize", 100)
                    parameter("fields", "files($FILE_FIELDS),nextPageToken")
                    if (currentPage != null) parameter("pageToken", currentPage)
                }
            }
            response["files"]?.jsonArray?.forEach { element ->
                items.add(parseFile(element.jsonObject))
            }
            pageToken = response["nextPageToken"]?.jsonPrimitive?.contentOrNull
        } while (pageToken != null)
        return items.filter { it.mimeType != DRIVE_FOLDER_MIME }
    }

    suspend fun findIndexFile(folderId: String): DriveRemoteFile? {
        val query = "'${escapeQueryValue(folderId)}' in parents and trashed=false and properties has { key='$PROP_KIND' and value='$KIND_INDEX' }"
        val response = executeJsonWithRetry { token ->
            httpClient.get("https://www.googleapis.com/drive/v3/files") {
                header(HttpHeaders.Authorization, "Bearer $token")
                parameter("q", query)
                parameter("spaces", "drive")
                parameter("pageSize", 10)
                parameter("fields", "files($FILE_FIELDS),nextPageToken")
            }
        }
        return response["files"]?.jsonArray?.firstOrNull()?.let { parseFile(it.jsonObject) }
    }

    suspend fun createFile(
        folderId: String,
        name: String,
        bytes: ByteArray,
        mimeType: String,
        properties: Map<String, String>
    ): DriveRemoteFile {
        val metadata = buildJsonObject {
            put("name", name)
            put("parents", buildJsonArray { add(folderId) })
            put("mimeType", mimeType)
            put("properties", properties.toJsonObject())
        }
        val response = executeJsonWithRetry { token ->
            httpClient.post("https://www.googleapis.com/upload/drive/v3/files") {
                header(HttpHeaders.Authorization, "Bearer $token")
                parameter("uploadType", "multipart")
                parameter("fields", FILE_FIELDS)
                val body = buildMultipartBody(metadata.toString(), bytes, mimeType)
                contentType(ContentType.parse("multipart/related; boundary=${body.boundary}"))
                setBody(body.bytes)
            }
        }
        return parseFile(response)
    }

    suspend fun updateFileContent(
        fileId: String,
        resourceKey: String?,
        name: String,
        bytes: ByteArray,
        properties: Map<String, String>,
        expectedVersion: String?,
        mediaMimeType: String = DRIVE_FILE_MIME
    ): DriveRemoteFile {
        if (expectedVersion != null) {
            val before = getFile(fileId, resourceKey)
            if (before.version != null && before.version != expectedVersion) {
                throw DriveConflictRaceException("Файл уже изменился на Диске (ожидалась версия $expectedVersion, сейчас ${before.version})")
            }
        }
        val metadata = buildJsonObject {
            put("name", name)
            put("properties", properties.toJsonObject())
        }
        val response = executeJsonWithRetry(resourceKey = resourceKey) { token ->
            httpClient.request("https://www.googleapis.com/upload/drive/v3/files/$fileId") {
                method = HttpMethod.Patch
                header(HttpHeaders.Authorization, "Bearer $token")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                parameter("uploadType", "multipart")
                parameter("fields", FILE_FIELDS)
                val body = buildMultipartBody(metadata.toString(), bytes, mediaMimeType)
                contentType(ContentType.parse("multipart/related; boundary=${body.boundary}"))
                setBody(body.bytes)
            }
        }
        val updated = parseFile(response)
        val expectedHash = properties[PROP_HASH]
        if (expectedHash != null && updated.contentHash != expectedHash) {
            throw DriveConflictRaceException("Во время загрузки файл на Диске был изменён другим устройством")
        }
        return updated
    }

    suspend fun updateFileMetadataOnly(
        fileId: String,
        resourceKey: String?,
        metadata: JsonObject
    ): DriveRemoteFile {
        val response = executeJsonWithRetry(resourceKey = resourceKey) { token ->
            httpClient.patch("https://www.googleapis.com/drive/v3/files/$fileId") {
                header(HttpHeaders.Authorization, "Bearer $token")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                contentType(ContentType.Application.Json)
                parameter("fields", FILE_FIELDS)
                setBody(metadata.toString())
            }
        }
        return parseFile(response)
    }

    suspend fun downloadFile(fileId: String, resourceKey: String? = null): ByteArray {
        return executeBytesWithRetry(resourceKey = resourceKey) { token ->
            httpClient.get("https://www.googleapis.com/drive/v3/files/$fileId") {
                header(HttpHeaders.Authorization, "Bearer $token")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                parameter("alt", "media")
                parameter("supportsAllDrives", "true")
            }
        }
    }

    suspend fun deleteFile(fileId: String, resourceKey: String? = null) {
        executeJsonWithRetry(resourceKey = resourceKey) { token ->
            httpClient.delete("https://www.googleapis.com/drive/v3/files/$fileId") {
                header(HttpHeaders.Authorization, "Bearer $token")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                parameter("supportsAllDrives", "true")
            }
        }
    }

    suspend fun trashFile(fileId: String, resourceKey: String? = null): DriveRemoteFile {
        return updateFileMetadataOnly(
            fileId = fileId,
            resourceKey = resourceKey,
            metadata = buildJsonObject { put("trashed", true) }
        )
    }

    suspend fun setAnyoneLinkWriter(fileId: String, resourceKey: String?, enabled: Boolean): String? {
        val listResponse = executeJsonWithRetry(resourceKey = resourceKey) { token ->
            httpClient.get("https://www.googleapis.com/drive/v3/files/$fileId/permissions") {
                header(HttpHeaders.Authorization, "Bearer $token")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                parameter("pageSize", 100)
                parameter("fields", "permissions(id,type,role),nextPageToken")
            }
        }
        val anyonePermissions = listResponse["permissions"]?.jsonArray.orEmpty().map { it.jsonObject }.filter {
            it["type"]?.jsonPrimitive?.contentOrNull == "anyone"
        }

        for (permission in anyonePermissions) {
            val permissionId = permission["id"]?.jsonPrimitive?.contentOrNull ?: continue
            executeJsonWithRetry(resourceKey = resourceKey) { token ->
                httpClient.delete("https://www.googleapis.com/drive/v3/files/$fileId/permissions/$permissionId") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                    parameter("supportsAllDrives", "true")
                }
            }
        }

        if (!enabled) return null

        val createResponse = executeJsonWithRetry(resourceKey = resourceKey) { token ->
            httpClient.post("https://www.googleapis.com/drive/v3/files/$fileId/permissions") {
                header(HttpHeaders.Authorization, "Bearer $token")
                if (!resourceKey.isNullOrBlank()) header("X-Goog-Drive-Resource-Keys", "$fileId/$resourceKey")
                contentType(ContentType.Application.Json)
                parameter("sendNotificationEmail", "false")
                parameter("fields", "id,type,role")
                setBody(
                    buildJsonObject {
                        put("role", "writer")
                        put("type", "anyone")
                        put("allowFileDiscovery", false)
                    }.toString()
                )
            }
        }
        return createResponse["id"]?.jsonPrimitive?.contentOrNull
    }

    private suspend fun executeJsonWithRetry(
        resourceKey: String? = null,
        block: suspend (String) -> io.ktor.client.statement.HttpResponse
    ): JsonObject {
        return parseResponseJson(executeWithRetry(resourceKey, block))
    }

    private suspend fun executeBytesWithRetry(
        resourceKey: String? = null,
        block: suspend (String) -> io.ktor.client.statement.HttpResponse
    ): ByteArray {
        val response = executeWithRetry(resourceKey, block)
        val bytes = response.body<ByteArray>()
        DriveApiLog.verbose("Drive API download ${response.call.request.method.value} ${response.call.request.url}: ${bytes.size} bytes")
        return bytes
    }

    private suspend fun executeWithRetry(
        resourceKey: String? = null,
        block: suspend (String) -> io.ktor.client.statement.HttpResponse
    ): io.ktor.client.statement.HttpResponse {
        return requestMutex.withLock {
            val startMark = kotlin.time.TimeSource.Monotonic.markNow()
            var token = try {
                getAccessToken(false)
            } catch (t: Throwable) {
                DriveApiLog.error("Drive API: токен доступа не получен (${t.message})", t)
                throw t
            }
            var response = try {
                block(token)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                DriveApiLog.error("Drive API: сетевой сбой запроса: ${t::class.simpleName}: ${t.message}", t)
                throw t
            }
            val method = response.call.request.method.value
            val url = response.call.request.url.toString()
            DriveApiLog.verbose("Drive API --> $method $url")
            if (response.status.value == 401) {
                DriveApiLog.info("Drive API 401 ($method $url): обновляем access token и повторяем запрос")
                token = try {
                    tokenProvider(true)
                } catch (t: Throwable) {
                    DriveApiLog.error("Drive API: обновление токена после 401 упало: ${t.message}", t)
                    throw t
                } ?: throw DriveAuthRequiredException().also {
                    DriveApiLog.error("Drive API: обновление токена после 401 не вернуло токен")
                }
                response = try {
                    block(token)
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    DriveApiLog.error("Drive API: сетевой сбой повторного запроса $method $url: ${t.message}", t)
                    throw t
                }
            }
            val elapsed = startMark.elapsedNow().inWholeMilliseconds
            if (response.status.value !in 200..299) {
                val text = try { response.bodyAsText() } catch (_: Throwable) { "" }
                val errorCode = parseErrorCode(text)
                DriveApiLog.error("Drive API <-- ${response.status.value} $method $url (${elapsed} мс, errorCode=$errorCode): ${text.take(2000)}")
                throw DriveApiException(response.status.value, errorCode, humanReadableError(response.status.value, errorCode, text))
            }
            DriveApiLog.verbose("Drive API <-- ${response.status.value} $method $url (${elapsed} мс)")
            response
        }
    }

    private suspend fun parseResponseJson(response: io.ktor.client.statement.HttpResponse): JsonObject {
        if (response.status.value == 204) return buildJsonObject {}
        val text = response.bodyAsText()
        if (text.isBlank()) return buildJsonObject {}
        if (DriveApiLog.verboseEnabled) {
            DriveApiLog.verbose("Drive API body: ${text.take(8000)}${if (text.length > 8000) "...(обрезано)" else ""}")
        }
        return try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            DriveApiLog.error("Drive API: не удалось распарсить JSON ответ: ${text.take(500)}", e)
            throw DriveApiException(500, message = "Некорректный ответ Google Drive API")
        }
    }

    private fun parseFile(obj: JsonObject): DriveRemoteFile {
        val caps = obj["capabilities"] as? JsonObject
        val owners = obj["owners"] as? JsonArray
        val props = (obj["properties"] as? JsonObject)?.mapNotNull { (k, v) ->
            val content = v.jsonPrimitive.contentOrNull
            if (content != null) k to content else null
        }?.toMap() ?: emptyMap()
        val webLink = obj["webViewLink"]?.jsonPrimitive?.contentOrNull
        val ownersArray = obj["owners"] as? JsonArray
        val isCurrentOwner = accountEmail?.let { email ->
            ownersArray?.any { owner -> owner.jsonObject["emailAddress"]?.jsonPrimitive?.contentOrNull == email }
        } ?: false
        return DriveRemoteFile(
            id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            mimeType = obj["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            trashed = obj["trashed"]?.jsonPrimitive?.booleanOrNull ?: false,
            version = obj["version"]?.jsonPrimitive?.contentOrNull,
            modifiedTime = obj["modifiedTime"]?.jsonPrimitive?.contentOrNull,
            headRevisionId = obj["headRevisionId"]?.jsonPrimitive?.contentOrNull,
            resourceKey = obj["resourceKey"]?.jsonPrimitive?.contentOrNull,
            properties = props,
            webViewLink = webLink,
            canEdit = caps?.get("canEdit")?.jsonPrimitive?.booleanOrNull ?: true,
            canShare = caps?.get("canShare")?.jsonPrimitive?.booleanOrNull ?: true,
            isOwner = isCurrentOwner,
            isPublicLink = (obj["permissions"] as? JsonArray).orEmpty().any {
                it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "anyone" &&
                    it.jsonObject["role"]?.jsonPrimitive?.contentOrNull == "writer"
            }
        )
    }

    private fun parseErrorCode(text: String): String? {
        return try {
            val obj = json.parseToJsonElement(text).jsonObject
            val err = obj["error"] as? JsonObject
            err?.get("errors")?.jsonArray?.firstOrNull()?.jsonObject?.get("reason")?.jsonPrimitive?.contentOrNull
                ?: err?.get("code")?.jsonPrimitive?.contentOrNull
        } catch (_: Throwable) {
            null
        }
    }

    private fun humanReadableError(status: Int, reason: String?, raw: String): String {
        val detail = try {
            json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        } catch (_: Throwable) { null }
        return when (status) {
            403 -> if (reason == "rateLimitExceeded" || reason == "userRateLimitExceeded") {
                "Превышен лимит запросов Google Drive. Синхронизация повторится позже."
            } else buildString {
                append("Нет доступа к файлу на Диске (403")
                if (!reason.isNullOrBlank()) append(", $reason")
                append(")")
                if (!detail.isNullOrBlank()) append(": $detail")
            }
            404 -> "Файл на Диске не найден или не открыт доступ для приложения (404)"
            429 -> "Google Drive временно ограничивает частоту запросов (429)"
            else -> detail ?: "Ошибка Google Drive API ($status)"
        }
    }

    private fun escapeQueryValue(value: String): String = value.replace("\\", "\\\\").replace("'", "\\'")

    private fun Map<String, String>.toJsonObject(): JsonObject = buildJsonObject {
        forEach { (k, v) -> put(k, v) }
    }

    private class MultipartBody(val bytes: ByteArray, val boundary: String)

    private fun buildMultipartBody(metadataJson: String, media: ByteArray, mediaMime: String): MultipartBody {
        val boundary = "cn_boundary_${Random.nextLong().toString(16).removePrefix("-")}"
        val crlf = "\r\n"
        val header = buildString {
            append("--$boundary$crlf")
            append("Content-Type: application/json; charset=UTF-8$crlf$crlf")
            append(metadataJson)
            append(crlf)
            append("--$boundary$crlf")
            append("Content-Disposition: form-data; name=\"file\"; filename=\"character.cb\"$crlf")
            append("Content-Type: $mediaMime$crlf$crlf")
        }.encodeToByteArray()
        val footer = "$crlf--$boundary--$crlf".encodeToByteArray()
        val result = ByteArray(header.size + media.size + footer.size)
        header.copyInto(result, 0)
        media.copyInto(result, header.size)
        footer.copyInto(result, header.size + media.size)
        return MultipartBody(result, boundary)
    }


}

internal suspend fun fetchDriveAccountInfo(accessToken: String): DriveAccountInfo {
    val client = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 30_000 } }
    try {
        val response = client.get("https://www.googleapis.com/drive/v3/about") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            parameter("fields", "user(permissionId,emailAddress,displayName)")
        }
        DriveApiLog.verbose("Drive API about --> GET https://www.googleapis.com/drive/v3/about (${response.status.value})")
        if (response.status.value !in 200..299) {
            val raw = try { response.bodyAsText() } catch (_: Throwable) { "" }
            DriveApiLog.error("Drive API about <-- ${response.status.value}: ${raw.take(1000)}")
            throw DriveApiException(response.status.value, message = "Не удалось получить данные аккаунта Google (${response.status.value})")
        }
        val root = Json { ignoreUnknownKeys = true }.parseToJsonElement(response.bodyAsText()).jsonObject
        val user = root["user"]?.jsonObject
        val email = user?.get("emailAddress")?.jsonPrimitive?.contentOrNull.orEmpty()
        val permissionId = user?.get("permissionId")?.jsonPrimitive?.contentOrNull
        val displayName = user?.get("displayName")?.jsonPrimitive?.contentOrNull.orEmpty()
        return DriveAccountInfo(
            key = permissionId ?: email.ifBlank { "unknown" },
            email = email,
            displayName = displayName.ifBlank { email }
        )
    } finally {
        client.close()
    }
}
