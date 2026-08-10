package com.kenkwok.architect.starter.inbox

import com.kenkwok.architect.core.event.ReliableEventHandler
import com.kenkwok.architect.starter.messaging.EventEnvelopeCodec

/** Decodes a raw Kafka value and routes it through signature verification and inbox deduplication. */
class ReliableKafkaDispatcher(
	private val codec: EventEnvelopeCodec,
	private val consumer: ReliableConsumerExecutor,
) {
	fun dispatch(
		consumerName: String,
		message: ByteArray,
		handler: ReliableEventHandler,
	): Boolean = consumer.consume(consumerName, codec.decode(message), handler)
}
