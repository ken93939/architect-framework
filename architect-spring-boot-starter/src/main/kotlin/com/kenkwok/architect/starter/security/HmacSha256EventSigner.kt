package com.kenkwok.architect.starter.security

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.MessageRejectedException
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signs canonical event metadata and payload bytes with HMAC-SHA256. Verification is constant
 * time and fails closed when the key ID, encoding, metadata, or payload does not match.
 */
class HmacSha256EventSigner(
	secret: String,
	private val keyId: String,
) : EventSigner {
	private val secretBytes = secret.toByteArray(StandardCharsets.UTF_8)
	private val key = SecretKeySpec(secretBytes, "HmacSHA256")

	init {
		require(secretBytes.size >= 32) { "Event-signing secret must contain at least 32 UTF-8 bytes" }
		require(keyId.isNotBlank() && keyId.length <= 100 && ':' !in keyId) {
			"Event-signing key ID must contain 1 to 100 characters and must not contain ':'"
		}
	}

	override fun sign(event: EventEnvelope): EventEnvelope =
		event.copy(signature = "$SIGNATURE_VERSION:$keyId:${Base64.getUrlEncoder().withoutPadding().encodeToString(mac(canonical(event)))}")

	override fun verify(event: EventEnvelope) {
		val parts = event.signature?.split(':', limit = 3)
		if (parts == null || parts.size != 3 || parts[0] != SIGNATURE_VERSION || parts[1] != keyId) {
			throw MessageRejectedException("Event ${event.eventId} has no trusted signature")
		}
		val supplied = runCatching { Base64.getUrlDecoder().decode(parts[2]) }.getOrNull()
		if (supplied == null || !MessageDigest.isEqual(supplied, mac(canonical(event.copy(signature = null))))) {
			throw MessageRejectedException("Event ${event.eventId} signature is invalid")
		}
	}

	private fun mac(value: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(value)

	private fun canonical(event: EventEnvelope): ByteArray =
		ByteArrayOutputStream().use { bytes ->
			DataOutputStream(bytes).use { output ->
				output.writeString(event.eventId.toString())
				output.writeString(event.eventType)
				output.writeInt(event.schemaVersion)
				output.writeString(event.aggregateId)
				output.writeLong(event.aggregateVersion)
				output.writeString(event.occurredAt.toString())
				output.writeString(event.producer)
				output.writeString(event.correlationId.toString())
				output.writeNullableString(event.causationId?.toString())
				output.writeNullableString(event.traceParent)
				output.writeString(event.contentType)
				output.writeInt(event.payload.size)
				output.write(event.payload)
			}
			bytes.toByteArray()
		}

	private fun DataOutputStream.writeString(value: String) {
		val encoded = value.toByteArray(StandardCharsets.UTF_8)
		writeInt(encoded.size)
		write(encoded)
	}

	private fun DataOutputStream.writeNullableString(value: String?) {
		writeBoolean(value != null)
		if (value != null) writeString(value)
	}

	private companion object {
		const val SIGNATURE_VERSION = "v1"
	}
}
