package com.kenkwok.architect.starter

import com.kenkwok.architect.core.EventEnvelope

interface EventSigner {
	fun sign(event: EventEnvelope): EventEnvelope

	fun verify(event: EventEnvelope)
}
