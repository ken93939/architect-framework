package com.kenkwok.architect.core.event

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFailsWith

class EventEnvelopeTests {
	@Test
	fun `rejects invalid aggregate versions`() {
		assertFailsWith<IllegalArgumentException> {
			EventEnvelope(
				eventType = "ticket.reserved",
				schemaVersion = 1,
				aggregateId = "ticket-1",
				aggregateVersion = -1,
				producer = "test",
				correlationId = UUID.randomUUID(),
				payload = byteArrayOf(),
			)
		}
	}

	@Test
	fun `rejects metadata that cannot fit persistence contracts`() {
		assertFailsWith<IllegalArgumentException> {
			EventEnvelope(
				eventType = "x".repeat(501),
				schemaVersion = 1,
				aggregateId = "ticket-1",
				aggregateVersion = 1,
				producer = "test",
				correlationId = UUID.randomUUID(),
				payload = byteArrayOf(),
			)
		}
	}
}
