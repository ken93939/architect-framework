package com.kenkwok.architect.starter.security

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.MessageRejectedException
import java.nio.ByteBuffer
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
	private val key = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")

	override fun sign(event: EventEnvelope): EventEnvelope =
		event.copy(signature = "$keyId:${Base64.getUrlEncoder().withoutPadding().encodeToString(mac(canonical(event)))}")

	override fun verify(event: EventEnvelope) {
		val parts = event.signature?.split(':', limit = 2)
		if (parts == null || parts.size != 2 || parts[0] != keyId) {
			throw MessageRejectedException("Event ${event.eventId} has no trusted signature")
		}
		val supplied = runCatching { Base64.getUrlDecoder().decode(parts[1]) }.getOrNull()
		if (supplied == null || !MessageDigest.isEqual(supplied, mac(canonical(event.copy(signature = null))))) {
			throw MessageRejectedException("Event ${event.eventId} signature is invalid")
		}
	}

	private fun mac(value: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(value)

	private fun canonical(event: EventEnvelope): ByteArray {
		val metadata =
			listOf(
				event.eventId,
				event.eventType,
				event.schemaVersion,
				event.aggregateId,
				event.aggregateVersion,
				event.occurredAt,
				event.producer,
				event.correlationId,
				event.causationId ?: "",
				event.traceParent ?: "",
				event.contentType,
			).joinToString("\u001f").toByteArray(StandardCharsets.UTF_8)
		return ByteBuffer
			.allocate(metadata.size + event.payload.size)
			.put(metadata)
			.put(event.payload)
			.array()
	}
}
