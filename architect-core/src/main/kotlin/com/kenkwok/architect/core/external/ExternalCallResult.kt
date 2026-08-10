package com.kenkwok.architect.core.external

sealed interface ExternalCallResult {
	data class Succeeded(
		val externalReference: String,
		val responseFingerprint: String? = null,
	) : ExternalCallResult

	data class Retryable(
		val reason: String,
	) : ExternalCallResult

	data class Ambiguous(
		val reason: String,
	) : ExternalCallResult

	data class Rejected(
		val reason: String,
	) : ExternalCallResult
}
