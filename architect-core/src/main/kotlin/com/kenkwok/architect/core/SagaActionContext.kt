package com.kenkwok.architect.core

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
