package com.hesamiq.srtmaker.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the user's Gemini API key using Android Keystore AES-256-GCM.
 *
 * Security note: Local encryption protects against casual inspection and keeps the key out of
 * ordinary preferences, Room, and logs. It is NOT equivalent to a server-side secret on a rooted
 * or compromised device.
 */
open class ApiKeyVault(private val context: Context) {
  private val keyAlias = "srt_maker_api_key_aes_v1"
  private val transformation = "AES/GCM/NoPadding"
  private val androidKeyStore = "AndroidKeyStore"
  private val vaultFile: File
    get() = File(context.noBackupFilesDir, "provider_vault.bin")

  open fun hasStoredKey(): Boolean = vaultFile.exists() && vaultFile.length() > 16

  open fun saveKey(rawKey: String) {
    val trimmed = rawKey.trim()
    require(trimmed.isNotEmpty()) { "API key must not be empty" }
    val cipher = Cipher.getInstance(transformation)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
    val payload = ByteArray(1 + iv.size + ciphertext.size)
    payload[0] = iv.size.toByte()
    System.arraycopy(iv, 0, payload, 1, iv.size)
    System.arraycopy(ciphertext, 0, payload, 1 + iv.size, ciphertext.size)
    vaultFile.parentFile?.mkdirs()
    vaultFile.writeBytes(payload)
  }

  open fun readKey(): String? {
    val file = vaultFile
    if (!file.exists()) return null
    return try {
      val payload = file.readBytes()
      if (payload.size <= 13) return null
      val ivLen = payload[0].toInt() and 0xFF
      if (ivLen !in 12..16 || payload.size <= 1 + ivLen) return null
      val iv = payload.copyOfRange(1, 1 + ivLen)
      val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
      val cipher = Cipher.getInstance(transformation)
      val spec = GCMParameterSpec(128, iv)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
      String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    } catch (_: Exception) {
      null
    }
  }

  fun clearKey() {
    if (vaultFile.exists()) {
      vaultFile.delete()
    }
  }

  fun computeKeyFingerprint(rawKey: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(rawKey.trim().toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(digest, Base64.NO_WRAP).take(24)
  }

  private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(androidKeyStore).apply { load(null) }
    val existing = keyStore.getKey(keyAlias, null) as? SecretKey
    if (existing != null) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, androidKeyStore)
    val spec =
      KeyGenParameterSpec.Builder(
          keyAlias,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build()
    generator.init(spec)
    return generator.generateKey()
  }

  companion object {
    fun maskForLog(value: String?): String {
      if (value.isNullOrBlank()) return "<empty>"
      return if (value.length <= 6) "****" else "${value.take(3)}***${value.takeLast(2)}"
    }
  }
}
