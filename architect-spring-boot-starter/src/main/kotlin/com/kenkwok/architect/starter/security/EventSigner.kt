package com.kenkwok.architect.starter.security

import com.kenkwok.architect.core.event.EventEnvelope

interface EventSigner {
	fun sign(event: EventEnvelope): EventEnvelope

	fun verify(event: EventEnvelope)
}
