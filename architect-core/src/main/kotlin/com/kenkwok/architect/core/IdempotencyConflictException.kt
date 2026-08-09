package com.kenkwok.architect.core

class IdempotencyConflictException(
	message: String,
) : RuntimeException(message)
