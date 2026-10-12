package com.kenkwok.architect.core.external

/**
 * Integrates one kind of state-changing external call with the durable operation worker.
 * [invoke] and [lookup] must use the operation's stable idempotency key; lookup resolves
 * timeouts without blindly repeating an effect that may already have happened.
 * A lookup may return [ExternalCallResult.Retryable] only when it establishes that a retry
 * with the same key is safe. Missing or eventually consistent status is [ExternalCallResult.Ambiguous].
 * Return nonsensitive reason text; it can be persisted for operators.
 */
interface ReliableExternalOperationAdapter {
	val operationType: String

	fun invoke(operation: ExternalOperation): ExternalCallResult

	fun lookup(operation: ExternalOperation): ExternalCallResult

	fun compensate(operation: ExternalOperation): ExternalCallResult =
		ExternalCallResult.Rejected("Compensation is not supported for $operationType")
}
