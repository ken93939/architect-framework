package com.kenkwok.architect.starter.messaging

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.MessageRejectedException
import com.kenkwok.architect.starter.security.HmacSha256EventSigner
import org.apache.avro.Schema
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AvroEventEnvelopeCodecTests {
	private val event =
		EventEnvelope(
			eventId = UUID.fromString("1eb78118-47ac-45fd-b25d-0430bc0c7778"),
			eventType = "ticket.reserved",
			schemaVersion = 1,
			aggregateId = "ticket-1",
			aggregateVersion = 3,
			occurredAt = Instant.parse("2026-08-09T00:00:00Z"),
			producer = "ticketing",
			correlationId = UUID.fromString("7131f283-fdda-46db-a20d-80c290424b0d"),
			payload = byteArrayOf(1, 2, 3),
		)

	@Test
	fun `round trips envelope metadata and payload`() {
		val decoded = AvroEventEnvelopeCodec().decode(AvroEventEnvelopeCodec().encode(event))

		assertEquals(event, decoded)
		assertContentEquals(event.payload, decoded.payload)
	}

	@Test
	fun `detects event tampering`() {
		val signer = HmacSha256EventSigner("a-secure-test-key-with-at-least-32-bytes", "key-1")
		val signed = signer.sign(event)
		signer.verify(signed)

		assertFailsWith<MessageRejectedException> { signer.verify(signed.copy(payload = byteArrayOf(9))) }
	}

	@Test
	fun `rejects backward incompatible payload schema changes`() {
		val current =
			Schema.Parser().parse(
				"""{"type":"record","name":"Ticket","fields":[{"name":"id","type":"string"}]}""",
			)
		val incompatible =
			Schema.Parser().parse(
				"""{"type":"record","name":"Ticket","fields":[{"name":"id","type":"long"}]}""",
			)

		assertFailsWith<IllegalArgumentException> {
			AvroContractCompatibility.requireBackwardCompatible(current, incompatible)
		}
	}
}
