package com.kenkwok.architect.starter.messaging

import com.kenkwok.architect.core.event.EventEnvelope

interface EventEnvelopeCodec {
	fun encode(event: EventEnvelope): ByteArray

	fun decode(bytes: ByteArray): EventEnvelope
}
