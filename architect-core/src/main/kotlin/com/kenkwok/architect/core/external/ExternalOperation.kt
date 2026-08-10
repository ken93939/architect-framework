package com.kenkwok.architect.core.external

import java.time.Instant
import java.util.UUID

data class ExternalOperation(
	val operationId: UUID,
	val operationType: String,
	val idempotencyKey: String,
	val request: ByteArray,
	val status: ExternalOperationStatus,
	val attempts: Int,
	val nextAttemptAt: Instant,
	val correlationId: UUID,
)
