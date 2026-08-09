package com.kenkwok.architect.core

interface ReliableExternalOperationAdapter {
	val operationType: String
	fun invoke(operation: ExternalOperation): ExternalCallResult
	fun lookup(operation: ExternalOperation): ExternalCallResult
	fun compensate(operation: ExternalOperation): ExternalCallResult =
		ExternalCallResult.Rejected("Compensation is not supported for $operationType")
}
