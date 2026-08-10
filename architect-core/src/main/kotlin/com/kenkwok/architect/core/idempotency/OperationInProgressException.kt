package com.kenkwok.architect.core.idempotency

class OperationInProgressException(
	message: String,
) : RuntimeException(message)
