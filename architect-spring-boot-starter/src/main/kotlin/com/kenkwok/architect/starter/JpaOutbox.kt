package com.kenkwok.architect.starter

import com.kenkwok.architect.core.EventEnvelope
import com.kenkwok.architect.core.EventPublisher
import com.kenkwok.architect.core.ReliableTransaction
import com.kenkwok.architect.core.ReliableTransactionContext
import org.springframework.data.domain.PageRequest
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class ClaimedOutboxMessage(
	val id: UUID,
	val destination: String,
	val partitionKey: String,
	val event: EventEnvelope,
	val attempts: Int,
	val leaseToken: UUID,
)

class JpaOutboxStore(
	private val repository: OutboxJpaRepository,
	private val codec: EventEnvelopeCodec,
	private val signer: EventSigner?,
) : EventPublisher {
	override fun publish(destination: String, event: EventEnvelope) {
		require(destination.isNotBlank()) { "destination must not be blank" }
		val signed = signer?.sign(event.copy(signature = null)) ?: event
		repository.save(
			OutboxEntity(
				id = signed.eventId,
				destination = destination,
				partitionKey = signed.aggregateId,
				aggregateId = signed.aggregateId,
				aggregateVersion = signed.aggregateVersion,
				eventType = signed.eventType,
				payload = codec.encode(signed),
				availableAt = signed.occurredAt,
				createdAt = Instant.now(),
			),
		)
	}

	fun claim(batchSize: Int, leaseDuration: Duration): List<ClaimedOutboxMessage> {
		val now = Instant.now()
		val token = UUID.randomUUID()
		return repository.findClaimable(
			setOf(OutboxStatus.PENDING, OutboxStatus.RETRY),
			OutboxStatus.IN_FLIGHT,
			now,
			PageRequest.of(0, batchSize),
		).map { entity ->
			entity.status = OutboxStatus.IN_FLIGHT
			entity.leaseToken = token
			entity.leaseUntil = now.plus(leaseDuration)
			entity.attempts++
			ClaimedOutboxMessage(
				entity.id, entity.destination, entity.partitionKey, codec.decode(entity.payload), entity.attempts, token,
			)
		}
	}

	fun markPublished(message: ClaimedOutboxMessage) {
		val entity = repository.findById(message.id).orElseThrow { IllegalStateException("Outbox ${message.id} disappeared") }
		check(entity.leaseToken == message.leaseToken) { "Outbox lease was lost for ${message.id}" }
		entity.status = OutboxStatus.PUBLISHED
		entity.publishedAt = Instant.now()
		entity.leaseToken = null
		entity.leaseUntil = null
	}

	fun markFailed(message: ClaimedOutboxMessage, error: Throwable, maxAttempts: Int) {
		val entity = repository.findById(message.id).orElse(null) ?: return
		if (entity.leaseToken != message.leaseToken) return
		val delaySeconds = minOf(300L, 1L shl minOf(8, message.attempts))
		entity.status = if (message.attempts >= maxAttempts) OutboxStatus.QUARANTINED else OutboxStatus.RETRY
		entity.availableAt = Instant.now().plusSeconds(delaySeconds)
		entity.leaseToken = null
		entity.leaseUntil = null
		entity.lastError = error.message?.take(2000) ?: error.javaClass.name
	}
}

class SpringReliableTransaction(
	private val transactions: TransactionTemplate,
	private val publisher: EventPublisher,
) : ReliableTransaction {
	override fun <T> execute(block: ReliableTransactionContext.() -> T): T =
		transactions.execute {
			block(object : ReliableTransactionContext {
				override fun publish(destination: String, event: EventEnvelope) = publisher.publish(destination, event)
			})
		}
}
