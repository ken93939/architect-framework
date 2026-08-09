package com.kenkwok.architect.core

import java.time.Duration

interface IdempotencyExecutor {
	fun execute(
		key: String,
		requestFingerprint: String,
		retention: Duration,
		operation: () -> IdempotentResult,
	): IdempotentResult
}
