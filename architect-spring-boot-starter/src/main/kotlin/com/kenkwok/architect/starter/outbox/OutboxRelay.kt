package com.kenkwok.architect.starter.outbox

import com.kenkwok.architect.starter.configuration.ArchitectProperties
import com.kenkwok.architect.starter.messaging.EventEnvelopeCodec
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.TimeUnit

/**
 * Polls committed outbox rows and publishes them to Kafka outside the business transaction.
 * Kafka acknowledgement is recorded afterward, so the only ambiguous failure produces a
 * duplicate delivery rather than a lost committed event.
 */
class OutboxRelay(
	private val store: JpaOutboxStore,
	private val transactions: TransactionTemplate,
	private val kafka: KafkaTemplate<String, ByteArray>,
	private val codec: EventEnvelopeCodec,
	private val properties: ArchitectProperties,
	private val meters: MeterRegistry,
) {
	@Scheduled(fixedDelayString = "\${architect.reliability.relay.fixed-delay:250ms}")
	fun publishAvailable() {
		val messages =
			transactions
				.execute {
					store.claim(properties.relay.batchSize, properties.relay.leaseDuration)
				}.orEmpty()
		messages.forEach(::publish)
	}

	private fun publish(message: ClaimedOutboxMessage) {
		val leaseRenewed =
			runCatching {
				transactions.execute { store.renewLease(message, properties.relay.leaseDuration) } == true
			}.getOrElse { error ->
				logger.warn("Outbox lease renewal failed id={} destination={}", message.id, message.destination, error)
				return
			}
		if (!leaseRenewed) {
			logger.info("Skipping outbox message after lease loss id={} destination={}", message.id, message.destination)
			return
		}
		runCatching {
			kafka
				.send(message.destination, message.partitionKey, codec.encode(message.event))
				.get(properties.relay.publishTimeout.toMillis(), TimeUnit.MILLISECONDS)
			transactions.executeWithoutResult { store.markPublished(message) }
			meters.counter("architect.outbox.published", "destination", message.destination).increment()
		}.onFailure { error ->
			logger.warn("Outbox publish failed id={} destination={} attempt={}", message.id, message.destination, message.attempts, error)
			transactions.executeWithoutResult { store.markFailed(message, error, properties.relay.maxAttempts) }
			meters.counter("architect.outbox.failed", "destination", message.destination).increment()
		}
	}

	companion object {
		private val logger = LoggerFactory.getLogger(OutboxRelay::class.java)
	}
}
