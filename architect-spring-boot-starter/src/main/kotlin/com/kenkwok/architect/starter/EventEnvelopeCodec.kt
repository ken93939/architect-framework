package com.kenkwok.architect.starter

import com.kenkwok.architect.core.EventEnvelope

interface EventEnvelopeCodec {
	fun encode(event: EventEnvelope): ByteArray

	fun decode(bytes: ByteArray): EventEnvelope
}
