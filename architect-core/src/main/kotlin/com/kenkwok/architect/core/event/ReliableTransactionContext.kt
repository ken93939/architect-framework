package com.kenkwok.architect.core.event

interface ReliableTransactionContext {
	fun publish(
		destination: String,
		event: EventEnvelope,
	)
}
