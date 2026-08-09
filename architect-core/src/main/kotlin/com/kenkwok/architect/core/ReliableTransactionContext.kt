package com.kenkwok.architect.core

interface ReliableTransactionContext {
	fun publish(
		destination: String,
		event: EventEnvelope,
	)
}
