package com.example.backup

import com.example.data.model.BackupPayload
import com.example.security.BackupCrypto
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object BackupSerializer {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(BackupPayload::class.java)

    fun serializeEncrypted(payload: BackupPayload, passphrase: String): ByteArray {
        val unsignedJson = adapter.toJson(payload.copy(checksumSha256 = ""))
        val checksum = BackupCrypto.sha256Hex(unsignedJson.toByteArray(Charsets.UTF_8))
        val signedPayload = payload.copy(checksumSha256 = checksum)
        val jsonBytes = adapter.toJson(signedPayload).toByteArray(Charsets.UTF_8)
        return BackupCrypto.encrypt(jsonBytes, passphrase)
    }

    fun deserializeAndVerify(rawBytes: ByteArray, passphrase: String): BackupPayload {
        val jsonBytes = if (BackupCrypto.isEncryptedBackup(rawBytes)) {
            BackupCrypto.decrypt(rawBytes, passphrase)
        } else {
            rawBytes
        }
        val json = String(jsonBytes, Charsets.UTF_8)
        val parsed = adapter.fromJson(json)
            ?: throw IllegalArgumentException("Backup JSON could not be parsed")

        if (parsed.checksumSha256.isNotBlank()) {
            val unsignedJson = adapter.toJson(parsed.copy(checksumSha256 = ""))
            val computed = BackupCrypto.sha256Hex(unsignedJson.toByteArray(Charsets.UTF_8))
            require(computed == parsed.checksumSha256) {
                "Backup integrity verification failed (checksum mismatch)"
            }
        }
        return parsed
    }

    fun verifyJsonIntegrity(json: String): BackupPayload {
        val parsed = adapter.fromJson(json)
            ?: throw IllegalArgumentException("Invalid backup content")
        if (parsed.checksumSha256.isNotBlank()) {
            val unsignedJson = adapter.toJson(parsed.copy(checksumSha256 = ""))
            val computed = BackupCrypto.sha256Hex(unsignedJson.toByteArray(Charsets.UTF_8))
            require(computed == parsed.checksumSha256) {
                "Checksum mismatch"
            }
        }
        return parsed
    }
}
