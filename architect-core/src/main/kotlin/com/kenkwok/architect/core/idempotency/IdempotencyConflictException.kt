package com.kenkwok.architect.core.idempotency

class IdempotencyConflictException(
	message: String,
) : RuntimeException(message)
