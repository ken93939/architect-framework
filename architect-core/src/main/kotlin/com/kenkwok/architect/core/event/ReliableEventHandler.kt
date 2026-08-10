package com.kenkwok.architect.core.event

fun interface ReliableEventHandler {
	fun handle(event: EventEnvelope)
}
