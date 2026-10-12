package com.kenkwok.architect.starter.security

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.MessageRejectedException
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFailsWith

class HmacSha256EventSignerTests {
	private val signer = HmacSha256EventSigner("a-secure-test-key-with-at-least-32-bytes", "key-1")

	@Test
	fun `length prefixes prevent metadata boundary collisions`() {
		val original = event(traceParent = "a\u001fb", contentType = "c")
		val collision = event(traceParent = "a", contentType = "b\u001fc")
		val signed = signer.sign(original)

		assertFailsWith<MessageRejectedException> {
			signer.verify(collision.copy(signature = signed.signature))
		}
	}

	@Test
	fun `rejects weak secrets and ambiguous key identifiers`() {
		assertFailsWith<IllegalArgumentException> { HmacSha256EventSigner("too-short", "key-1") }
		assertFailsWith<IllegalArgumentException> {
			HmacSha256EventSigner("a-secure-test-key-with-at-least-32-bytes", "invalid:key")
		}
	}

	private fun event(
		traceParent: String,
		contentType: String,
	) = EventEnvelope(
		eventId = UUID.fromString("1eb78118-47ac-45fd-b25d-0430bc0c7778"),
		eventType = "ticket.reserved",
		schemaVersion = 1,
		aggregateId = "ticket-1",
		aggregateVersion = 1,
		producer = "test",
		correlationId = UUID.fromString("7131f283-fdda-46db-a20d-80c290424b0d"),
		traceParent = traceParent,
		contentType = contentType,
		payload = byteArrayOf(1, 2, 3),
	)
}
