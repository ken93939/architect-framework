package com.kenkwok.architect.starter.security

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Protects persisted sensitive values with AES-256-GCM. The purpose string is authenticated data,
 * preventing ciphertext copied from one record type or key from being accepted in another.
 */
class AesGcmSensitiveDataProtector(
	keyBase64: String,
	private val keyId: String,
) : SensitiveDataProtector {
	private val keyBytes =
		runCatching { Base64.getDecoder().decode(keyBase64) }
			.getOrElse { throw IllegalArgumentException("Data-protection key must be valid Base64", it) }
	private val key = SecretKeySpec(keyBytes, "AES")
	private val random = SecureRandom()

	init {
		require(keyId.isNotBlank()) { "Data-protection key ID must not be blank" }
		require(keyBytes.size == 32) { "Data-protection key must decode to 32 bytes" }
	}

	override fun protect(
		purpose: String,
		plaintext: ByteArray,
	): ByteArray {
		val nonce = ByteArray(12).also(random::nextBytes)
		val cipher =
			Cipher.getInstance("AES/GCM/NoPadding").apply {
				init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
				updateAAD(aad(purpose))
			}
		val ciphertext = cipher.doFinal(plaintext)
		val keyIdBytes = keyId.toByteArray(StandardCharsets.UTF_8)
		require(keyIdBytes.size <= 255) { "Data-protection key ID is too long" }
		return ByteBuffer
			.allocate(2 + keyIdBytes.size + nonce.size + ciphertext.size)
			.put(1)
			.put(keyIdBytes.size.toByte())
			.put(keyIdBytes)
			.put(nonce)
			.put(ciphertext)
			.array()
	}

	override fun unprotect(
		purpose: String,
		protected: ByteArray,
	): ByteArray {
		val buffer = ByteBuffer.wrap(protected)
		require(buffer.remaining() >= 2 + 12 + 16 && buffer.get().toInt() == 1) { "Unsupported protected value" }
		val keyIdLength = buffer.get().toInt() and 0xff
		require(buffer.remaining() >= keyIdLength + 12 + 16) { "Malformed protected value" }
		val storedKeyId = ByteArray(keyIdLength).also(buffer::get).toString(StandardCharsets.UTF_8)
		require(storedKeyId == keyId) { "No data-protection key is available for $storedKeyId" }
		val nonce = ByteArray(12).also(buffer::get)
		val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
		return Cipher
			.getInstance("AES/GCM/NoPadding")
			.apply {
				init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
				updateAAD(aad(purpose))
			}.doFinal(ciphertext)
	}

	private fun aad(purpose: String) = "architect:$purpose".toByteArray(StandardCharsets.UTF_8)
}
