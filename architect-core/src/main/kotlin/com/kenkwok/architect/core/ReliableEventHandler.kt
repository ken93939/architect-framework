package com.kenkwok.architect.core

fun interface ReliableEventHandler {
	fun handle(event: EventEnvelope)
}
