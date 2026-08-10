package com.kenkwok.architect.core.idempotency

import java.time.Duration

/**
 * Serializes execution for an idempotency key and caches the completed response.
 * Reusing a key with another fingerprint is rejected instead of replaying an unrelated result.
 */
interface IdempotencyExecutor {
	fun execute(
		key: String,
		requestFingerprint: String,
		retention: Duration,
		operation: () -> IdempotentResult,
	): IdempotentResult
}
