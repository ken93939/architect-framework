package com.kenkwok.architect.core.idempotency

data class IdempotentResult(
	val statusCode: Int,
	val contentType: String,
	val body: ByteArray,
) {
	override fun equals(other: Any?): Boolean =
		this === other ||
			other is IdempotentResult &&
			statusCode == other.statusCode &&
			contentType == other.contentType &&
			body.contentEquals(other.body)

	override fun hashCode(): Int = 31 * statusCode + body.contentHashCode()
}
