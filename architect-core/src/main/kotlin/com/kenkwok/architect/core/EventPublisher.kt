package com.kenkwok.architect.core

interface EventPublisher {
	fun publish(
		destination: String,
		event: EventEnvelope,
	)
}
