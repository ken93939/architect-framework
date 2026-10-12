package com.kenkwok.architect.core.idempotency

data class IdempotentResult(
	val statusCode: Int,
	val contentType: String,
	val body: ByteArray,
) {
	init {
		require(statusCode in 100..599) { "statusCode must be a valid HTTP status" }
		require(contentType.isNotBlank() && contentType.length <= 200) { "contentType must contain 1 to 200 characters" }
	}

	override fun equals(other: Any?): Boolean =
		this === other ||
			other is IdempotentResult &&
			statusCode == other.statusCode &&
			contentType == other.contentType &&
			body.contentEquals(other.body)

	override fun hashCode(): Int = 31 * statusCode + body.contentHashCode()
}
