package com.kenkwok.architect.core

import java.time.Instant
import java.util.UUID

enum class ExternalOperationStatus { PENDING, IN_PROGRESS, SUCCEEDED, RETRYABLE, MANUAL_REVIEW, COMPENSATING, COMPENSATED, FAILED }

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

sealed interface ExternalCallResult {
	data class Succeeded(val externalReference: String, val responseFingerprint: String? = null) : ExternalCallResult
	data class Retryable(val reason: String) : ExternalCallResult
	data class Ambiguous(val reason: String) : ExternalCallResult
	data class Rejected(val reason: String) : ExternalCallResult
}

interface ReliableExternalOperationAdapter {
	val operationType: String
	fun invoke(operation: ExternalOperation): ExternalCallResult
	fun lookup(operation: ExternalOperation): ExternalCallResult
	fun compensate(operation: ExternalOperation): ExternalCallResult =
		ExternalCallResult.Rejected("Compensation is not supported for $operationType")
}

interface ExternalOperationScheduler {
	fun schedule(operationType: String, idempotencyKey: String, request: ByteArray, correlationId: UUID): UUID
}
