package com.kenkwok.architect.starter.inbox

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.ReliableEventHandler
import com.kenkwok.architect.starter.security.EventSigner
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

/**
 * Guards a business event handler with the durable inbox. The inbox insert, handler side
 * effects, and any nested outbox events share one JPA transaction. Sequential duplicates skip
 * the handler; concurrent insert races roll back and are safely retried by Kafka.
 */
class ReliableConsumerExecutor(
	private val repository: InboxJpaRepository,
	private val transactions: TransactionTemplate,
	private val signer: EventSigner?,
	private val meters: MeterRegistry,
) {
	/** Handler side effects and inbox insertion participate in the same JPA transaction. */
	fun consume(
		consumer: String,
		event: EventEnvelope,
		handler: ReliableEventHandler,
	): Boolean {
		signer?.verify(event)
		return transactions.execute {
			val id = InboxId(consumer, event.eventId)
			if (repository.existsById(id)) {
				meters.counter("architect.inbox.duplicate", "consumer", consumer).increment()
				return@execute false
			}
			repository.saveAndFlush(
				InboxEntity(id, event.eventType, event.correlationId, Instant.now()),
			)
			handler.handle(event)
			repository.getReferenceById(id).processedAt = Instant.now()
			meters.counter("architect.inbox.processed", "consumer", consumer).increment()
			true
		}
	}
}
