package com.example.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object PinSecurity {
    private const val ITERATIONS = 12_000
    private const val KEY_LENGTH_BITS = 256
    private val random = SecureRandom()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        val clean = trim()
        require(clean.length % 2 == 0) { "Invalid hex length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.toHex()
    }

    fun hashPin(pin: String, saltHex: String): String {
        val salt = saltHex.hexToBytes()
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        return derived.toHex()
    }

    fun verifyPin(inputPin: String, storedHash: String, saltHex: String): Boolean {
        if (storedHash.isBlank() || saltHex.isBlank()) return false
        val computed = hashPin(inputPin, saltHex)
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8)
        )
    }
}

object BackupCrypto {
    private val MAGIC_HEADER = "EXMB1".toByteArray(Charsets.US_ASCII)
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val ITERATIONS = 30_000
    private val random = SecureRandom()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray {
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainBytes)
        return MAGIC_HEADER + salt + iv + cipherBytes
    }

    fun decrypt(envelope: ByteArray, passphrase: String): ByteArray {
        val headerLen = MAGIC_HEADER.size
        require(envelope.size > headerLen + SALT_LEN + IV_LEN + 16) {
            "Invalid backup file format"
        }
        val header = envelope.copyOfRange(0, headerLen)
        require(header.contentEquals(MAGIC_HEADER)) {
            "Unsupported backup header"
        }
        val salt = envelope.copyOfRange(headerLen, headerLen + SALT_LEN)
        val iv = envelope.copyOfRange(headerLen + SALT_LEN, headerLen + SALT_LEN + IV_LEN)
        val cipherBytes = envelope.copyOfRange(headerLen + SALT_LEN + IV_LEN, envelope.size)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherBytes)
    }

    fun isEncryptedBackup(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC_HEADER.size) return false
        return bytes.copyOfRange(0, MAGIC_HEADER.size).contentEquals(MAGIC_HEADER)
    }

    /**
     * Generates a stable key phrase scoped to the connected Google account email when the user
     * opts for automatic Google Drive backup without typing a passphrase every time.
     * Note: Manual encrypted exports can use a custom user passphrase.
     */
    fun deriveAccountKey(googleEmail: String): String {
        val normalized = googleEmail.trim().lowercase()
        val digest = sha256Hex("expense-manager-v1:$normalized:drive-appdata".toByteArray(Charsets.UTF_8))
        return digest
    }
}
