package com.aihub.proxyapp.security

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = FORMAT_V1,
    val salt: String,
    val iv: String,
    val ciphertext: String,
) {
    companion object {
        const val FORMAT_V1 = "AIHUB_BACKUP_V1"
    }
}

object SecurityUtils {

    private const val PBKDF2_PREFIX = "pbkdf2:"
    private const val PIN_PBKDF2_ITERATIONS = 65_536

    private val secureRandom = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun generateSaltHex(bytes: Int = 16): String {
        val data = ByteArray(bytes)
        secureRandom.nextBytes(data)
        return data.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String, salt: String): String {
        val spec = PBEKeySpec(
            pin.toCharArray(),
            salt.toByteArray(StandardCharsets.UTF_8),
            PIN_PBKDF2_ITERATIONS,
            256,
        )
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        spec.clearPassword()
        val hex = derived.joinToString("") { "%02x".format(it) }
        return "$PBKDF2_PREFIX$hex"
    }

    private fun hashPinLegacySha256(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$salt:$pin".toByteArray(StandardCharsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, salt: String?, expectedHash: String?): Boolean {
        if (salt.isNullOrBlank() || expectedHash.isNullOrBlank()) return false
        val actual = if (expectedHash.startsWith(PBKDF2_PREFIX)) {
            hashPin(pin, salt)
        } else {
            hashPinLegacySha256(pin, salt)
        }
        return MessageDigest.isEqual(
            actual.toByteArray(StandardCharsets.UTF_8),
            expectedHash.toByteArray(StandardCharsets.UTF_8),
        )
    }

    fun encryptBackup(plaintextJson: String, passphrase: String): Result<String> {
        return try {
            require(passphrase.length >= 4) { "Passphrase must be at least 4 characters." }
            val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
            val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
            val key = deriveAesKey(passphrase, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plaintextJson.toByteArray(StandardCharsets.UTF_8))

            val envelope = EncryptedBackupEnvelope(
                salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                iv = Base64.encodeToString(iv, Base64.NO_WRAP),
                ciphertext = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            )
            Result.success(json.encodeToString(envelope))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun decryptBackup(bundleText: String, passphrase: String): Result<String> {
        return try {
            val trimmed = bundleText.trim()
            if (trimmed.contains("\"accounts\"") && !trimmed.contains(EncryptedBackupEnvelope.FORMAT_V1)) {
                return Result.success(trimmed)
            }
            require(passphrase.isNotEmpty()) { "Passphrase is required to decrypt this backup." }
            val envelope = json.decodeFromString<EncryptedBackupEnvelope>(trimmed)
            require(envelope.format == EncryptedBackupEnvelope.FORMAT_V1) {
                "Unsupported backup format: ${envelope.format}"
            }

            val salt = Base64.decode(envelope.salt, Base64.NO_WRAP)
            val iv = Base64.decode(envelope.iv, Base64.NO_WRAP)
            val ciphertext = Base64.decode(envelope.ciphertext, Base64.NO_WRAP)
            val key = deriveAesKey(passphrase, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val decrypted = cipher.doFinal(ciphertext)
            Result.success(String(decrypted, StandardCharsets.UTF_8))
        } catch (t: Throwable) {
            Result.failure(IllegalArgumentException("Decryption failed: check your passphrase or backup file.", t))
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
        return try {
            if (content.length > 2900) return null
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
                }
            }
            bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            bitmap.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 65_536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }
}
