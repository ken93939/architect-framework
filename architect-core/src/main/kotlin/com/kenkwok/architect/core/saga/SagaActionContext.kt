package com.kenkwok.architect.core.saga

import com.kenkwok.architect.core.event.EventEnvelope
import java.util.UUID

interface SagaActionContext {
	val sagaId: UUID
	val correlationId: UUID

	fun emit(
		destination: String,
		event: EventEnvelope,
	)

	fun requestCompensation(
		destination: String,
		event: EventEnvelope,
	)
}
