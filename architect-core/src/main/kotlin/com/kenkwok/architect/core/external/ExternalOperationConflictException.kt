package com.kenkwok.architect.core.external

/** Raised when an external-operation idempotency key is reused for different input. */
class ExternalOperationConflictException(
	message: String,
) : RuntimeException(message)
