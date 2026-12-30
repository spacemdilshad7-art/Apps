package com.example.backup

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DriveBackupFile(
    val id: String,
    val name: String,
    val createdTime: String,
    val sizeBytes: Long
)

object GoogleDriveBackupClient {
    const val DRIVE_APPDATA_SCOPE = "oauth2:https://www.googleapis.com/auth/drive.appdata"
    const val DRIVE_APPDATA_SCOPE_RAW = "https://www.googleapis.com/auth/drive.appdata"

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun getAccessToken(context: Context, accountEmail: String): String =
        withContext(Dispatchers.IO) {
            val account = android.accounts.Account(accountEmail, "com.google")
            GoogleAuthUtil.getToken(context, account, DRIVE_APPDATA_SCOPE)
        }

    suspend fun listBackups(accessToken: String): List<DriveBackupFile> =
        withContext(Dispatchers.IO) {
            val url = "https://www.googleapis.com/drive/v3/files" +
                "?spaces=appDataFolder" +
                "&fields=files(id,name,createdTime,size)" +
                "&orderBy=createdTime%20desc" +
                "&pageSize=25"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Drive list failed (${response.code}): ${extractError(body)}")
                }
                val root = JSONObject(body)
                val arr = root.optJSONArray("files") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            DriveBackupFile(
                                id = obj.optString("id"),
                                name = obj.optString("name"),
                                createdTime = obj.optString("createdTime"),
                                sizeBytes = obj.optString("size").toLongOrNull() ?: 0L
                            )
                        )
                    }
                }
            }
        }

    suspend fun uploadEncryptedBackup(
        accessToken: String,
        fileName: String,
        encryptedBytes: ByteArray
    ): DriveBackupFile = withContext(Dispatchers.IO) {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("parents", org.json.JSONArray().put("appDataFolder"))
            put("mimeType", "application/octet-stream")
        }.toString()

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .addPart(encryptedBytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,createdTime,size")
            .addHeader("Authorization", "Bearer $accessToken")
            .post(multipart)
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Drive upload failed (${response.code}): ${extractError(body)}")
            }
            val obj = JSONObject(body)
            DriveBackupFile(
                id = obj.optString("id"),
                name = obj.optString("name", fileName),
                createdTime = obj.optString("createdTime"),
                sizeBytes = obj.optString("size").toLongOrNull() ?: encryptedBytes.size.toLong()
            )
        }
    }

    suspend fun downloadBackup(accessToken: String, fileId: String): ByteArray =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string().orEmpty()
                    throw IOException("Drive download failed (${response.code}): ${extractError(err)}")
                }
                response.body?.bytes() ?: throw IOException("Empty backup response")
            }
        }

    private fun extractError(body: String): String {
        return try {
            JSONObject(body).optJSONObject("error")?.optString("message") ?: body.take(160)
        } catch (_: Exception) {
            body.take(160)
        }
    }
}
