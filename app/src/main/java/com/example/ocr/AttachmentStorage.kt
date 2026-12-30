package com.example.ocr

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.data.db.BillAttachmentEntity
import com.example.data.model.BackupAttachmentBlob
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object AttachmentStorage {
    private const val MAX_BACKUP_FILE_BYTES = 8L * 1024L * 1024L // 8 MB safety limit per embedded bill

    fun billsDir(context: Context): File =
        File(context.filesDir, "bills").apply { mkdirs() }

    fun tempCameraFile(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    fun extensionFromMime(mimeType: String, fileName: String = ""): String {
        return when {
            mimeType.contains("pdf", ignoreCase = true) -> "pdf"
            mimeType.contains("png", ignoreCase = true) -> "png"
            mimeType.contains("jpeg", ignoreCase = true) || mimeType.contains("jpg", ignoreCase = true) -> "jpg"
            fileName.contains('.') -> fileName.substringAfterLast('.').lowercase().take(4)
            else -> "jpg"
        }
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)
                } else null
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment ?: "bill_${System.currentTimeMillis()}"
    }

    fun copyUriToPrivateStorage(context: Context, sourceUri: Uri, preferredMime: String? = null): Triple<File, String, String> {
        val resolver = context.contentResolver
        val originalName = resolveDisplayName(context, sourceUri)
        val mime = preferredMime ?: resolver.getType(sourceUri) ?: when {
            originalName.endsWith(".pdf", true) -> "application/pdf"
            originalName.endsWith(".png", true) -> "image/png"
            else -> "image/jpeg"
        }
        val ext = extensionFromMime(mime, originalName)
        val destFile = File(billsDir(context), "bill_${UUID.randomUUID()}.$ext")
        resolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        } ?: error("Cannot read selected bill file")
        return Triple(destFile, originalName, mime)
    }

    fun copyBytesToPrivateStorage(context: Context, bytes: ByteArray, ext: String, attachmentId: String): File {
        val destFile = File(billsDir(context), "bill_${attachmentId}.${ext.ifBlank { "jpg" }}")
        FileOutputStream(destFile).use { it.write(bytes) }
        return destFile
    }

    fun deleteFileQuietly(path: String) {
        try {
            if (path.isNotBlank()) File(path).delete()
        } catch (_: Exception) {
        }
    }

    fun shareAttachment(context: Context, attachment: BillAttachmentEntity) {
        val file = File(attachment.localFilePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = attachment.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, attachment.originalFileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, attachment.originalFileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun saveAttachmentToUri(context: Context, attachment: BillAttachmentEntity, destUri: Uri): Boolean {
        val file = File(attachment.localFilePath)
        if (!file.exists()) return false
        return try {
            context.contentResolver.openOutputStream(destUri)?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun encodeAttachmentsForBackup(attachments: List<BillAttachmentEntity>): List<BackupAttachmentBlob> {
        return attachments.mapNotNull { att ->
            val file = File(att.localFilePath)
            if (!file.exists() || file.length() > MAX_BACKUP_FILE_BYTES) return@mapNotNull null
            try {
                val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                BackupAttachmentBlob(
                    attachmentId = att.id,
                    base64Content = b64,
                    fileExtension = extensionFromMime(att.mimeType, att.originalFileName)
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    fun restoreAttachmentBlobs(
        context: Context,
        attachments: List<BillAttachmentEntity>,
        blobs: List<BackupAttachmentBlob>
    ): List<BillAttachmentEntity> {
        val blobMap = blobs.associateBy { it.attachmentId }
        return attachments.map { att ->
            val blob = blobMap[att.id]
            if (blob != null) {
                try {
                    val bytes = Base64.decode(blob.base64Content, Base64.DEFAULT)
                    val restoredFile = copyBytesToPrivateStorage(context, bytes, blob.fileExtension, att.id)
                    att.copy(localFilePath = restoredFile.absolutePath, fileSizeBytes = restoredFile.length())
                } catch (_: Exception) {
                    att
                }
            } else {
                att
            }
        }
    }
}
