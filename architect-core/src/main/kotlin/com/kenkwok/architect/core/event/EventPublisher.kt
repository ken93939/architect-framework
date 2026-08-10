package com.kenkwok.architect.core.event

interface EventPublisher {
	fun publish(
		destination: String,
		event: EventEnvelope,
	)
}
