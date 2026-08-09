package com.kenkwok.architect.starter

import com.kenkwok.architect.core.ReliableEventHandler

class ReliableKafkaDispatcher(
	private val codec: EventEnvelopeCodec,
	private val consumer: ReliableConsumerExecutor,
) {
	fun dispatch(consumerName: String, message: ByteArray, handler: ReliableEventHandler): Boolean =
		consumer.consume(consumerName, codec.decode(message), handler)
}
