package com.offline.reminder.backup

import android.net.Uri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class DriveBackupFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedTime: String?
)

class GoogleDriveBackupClient(private val accessToken: String) {
    suspend fun listAppDataFiles(): List<DriveBackupFile> = withContext(Dispatchers.IO) {
        val allFiles = mutableListOf<DriveBackupFile>()
        var pageToken: String? = null
        do {
            val query = buildString {
                append("spaces=appDataFolder&pageSize=100&fields=nextPageToken,files(id,name,size,modifiedTime)")
                pageToken?.let { append("&pageToken=").append(Uri.encode(it)) }
            }
            val response = request("GET", "https://www.googleapis.com/drive/v3/files?$query")
            val root = JSONObject(response)
            val files = root.optJSONArray("files")
            if (files != null) {
                for (index in 0 until files.length()) {
                    val file = files.getJSONObject(index)
                    allFiles += DriveBackupFile(
                        id = file.getString("id"),
                        name = file.getString("name"),
                        sizeBytes = file.optString("size").toLongOrNull() ?: 0L,
                        modifiedTime = file.optString("modifiedTime").takeIf(String::isNotBlank)
                    )
                }
            }
            pageToken = root.optString("nextPageToken").takeIf(String::isNotBlank)
            require(allFiles.size <= 1000) { "Too many backup files are stored in this Google account." }
        } while (pageToken != null)
        allFiles
    }

    suspend fun download(fileId: String): ByteArray = withContext(Dispatchers.IO) {
        requestBytes("GET", "https://www.googleapis.com/drive/v3/files/${Uri.encode(fileId)}?alt=media")
    }

    suspend fun upload(name: String, contentType: String, content: ByteArray): DriveBackupFile =
        withContext(Dispatchers.IO) {
            require(name.startsWith("kram-") && '/' !in name && '\\' !in name) {
                "The backup filename is invalid."
            }
            val boundary = "kram_${UUID.randomUUID()}"
            val metadata = JSONObject()
                .put("name", name)
                .put("parents", org.json.JSONArray().put("appDataFolder"))
                .put("mimeType", contentType)
            val body = multipartBody(boundary, metadata.toString().toByteArray(Charsets.UTF_8), contentType, content)
            val response = requestBytes(
                method = "POST",
                url = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,size,modifiedTime",
                contentType = "multipart/related; boundary=$boundary",
                body = body
            )
            val file = JSONObject(response.toString(Charsets.UTF_8))
            DriveBackupFile(
                id = file.getString("id"),
                name = file.getString("name"),
                sizeBytes = file.optString("size").toLongOrNull() ?: content.size.toLong(),
                modifiedTime = file.optString("modifiedTime").takeIf(String::isNotBlank)
            )
        }

    suspend fun getAccountEmail(): String = withContext(Dispatchers.IO) {
        val response = requestBytes(
            "GET",
            "https://www.googleapis.com/oauth2/v2/userinfo",
            accept = "application/json"
        )
        JSONObject(response.toString(Charsets.UTF_8)).getString("email")
    }

    private fun request(method: String, url: String): String =
        requestBytes(method, url).toString(Charsets.UTF_8)

    private fun requestBytes(
        method: String,
        url: String,
        contentType: String? = null,
        body: ByteArray? = null,
        accept: String = "application/json"
    ): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", accept)
            contentType?.let { setRequestProperty("Content-Type", it) }
            if (body != null) doOutput = true
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(response.toString(Charsets.UTF_8)).optJSONObject("error")?.optString("message") }
                    .getOrNull()
                    ?.takeIf(String::isNotBlank)
                response.fill(0)
                if (status == 401) throw IOException("Google authorization expired. Reconnect the account and try again.")
                throw IOException(detail ?: "Google Drive request failed (HTTP $status).")
            }
            return response
        } catch (failure: IOException) {
            throw failure
        } catch (failure: Exception) {
            throw IOException("Google Drive request could not be completed.", failure)
        } finally {
            connection.disconnect()
        }
    }

    private fun multipartBody(
        boundary: String,
        metadata: ByteArray,
        mediaType: String,
        content: ByteArray
    ): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write("Content-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray(Charsets.UTF_8))
        output.write(metadata)
        output.write("\r\n--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write("Content-Type: $mediaType\r\n\r\n".toByteArray(Charsets.UTF_8))
        output.write(content)
        output.write("\r\n--$boundary--".toByteArray(Charsets.UTF_8))
        metadata.fill(0)
        return output.toByteArray()
    }
}
