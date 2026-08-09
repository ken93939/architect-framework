package com.kenkwok.architect.core

import java.util.UUID

interface ExternalOperationScheduler {
	fun schedule(
		operationType: String,
		idempotencyKey: String,
		request: ByteArray,
		correlationId: UUID,
	): UUID
}
