package com.kenkwok.architect.starter.outbox

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.EventPublisher
import com.kenkwok.architect.starter.messaging.EventEnvelopeCodec
import com.kenkwok.architect.starter.security.EventSigner
import org.springframework.data.domain.PageRequest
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

/**
 * Persists signed event envelopes in the transactional outbox and manages publisher leases.
 * Claiming never deletes a message: a crashed relay loses its lease and another replica can
 * safely republish the same immutable event ID.
 */
class JpaOutboxStore(
	private val repository: OutboxJpaRepository,
	private val codec: EventEnvelopeCodec,
	private val signer: EventSigner?,
) : EventPublisher {
	override fun publish(
		destination: String,
		event: EventEnvelope,
	) {
		require(destination.isNotBlank() && destination.length <= 249) { "destination must contain 1 to 249 characters" }
		val signed = signer?.sign(event.copy(signature = null)) ?: event
		val now = Instant.now()
		repository.save(
			OutboxEntity(
				id = signed.eventId,
				destination = destination,
				partitionKey = signed.aggregateId,
				aggregateId = signed.aggregateId,
				aggregateVersion = signed.aggregateVersion,
				eventType = signed.eventType,
				payload = codec.encode(signed),
				availableAt = now,
				createdAt = now,
			),
		)
	}

	fun claim(
		batchSize: Int,
		leaseDuration: Duration,
	): List<ClaimedOutboxMessage> {
		require(batchSize > 0) { "batchSize must be positive" }
		require(!leaseDuration.isZero && !leaseDuration.isNegative) { "leaseDuration must be positive" }
		val now = Instant.now()
		val token = UUID.randomUUID()
		return repository
			.findClaimable(
				setOf(OutboxStatus.PENDING, OutboxStatus.RETRY),
				OutboxStatus.IN_FLIGHT,
				now,
				PageRequest.of(0, batchSize),
			).mapNotNull { entity ->
				val event =
					try {
						codec.decode(entity.payload)
					} catch (error: Exception) {
						// One damaged record must not roll back every healthy row in the batch.
						entity.status = OutboxStatus.QUARANTINED
						entity.leaseToken = null
						entity.leaseUntil = null
						entity.lastError = "Stored event cannot be decoded: ${error.javaClass.simpleName}"
						return@mapNotNull null
					}
				entity.status = OutboxStatus.IN_FLIGHT
				entity.leaseToken = token
				entity.leaseUntil = now.plus(leaseDuration)
				entity.attempts++
				ClaimedOutboxMessage(
					entity.id,
					entity.destination,
					entity.partitionKey,
					event,
					entity.attempts,
					token,
				)
			}
	}

	fun renewLease(
		message: ClaimedOutboxMessage,
		leaseDuration: Duration,
	): Boolean {
		val entity = repository.findLocked(message.id) ?: return false
		if (entity.status != OutboxStatus.IN_FLIGHT || entity.leaseToken != message.leaseToken) return false
		entity.leaseUntil = Instant.now().plus(leaseDuration)
		return true
	}

	fun markPublished(message: ClaimedOutboxMessage) {
		val entity = repository.findLocked(message.id) ?: throw IllegalStateException("Outbox ${message.id} disappeared")
		check(entity.status == OutboxStatus.IN_FLIGHT && entity.leaseToken == message.leaseToken) {
			"Outbox lease was lost for ${message.id}"
		}
		entity.status = OutboxStatus.PUBLISHED
		entity.publishedAt = Instant.now()
		entity.leaseToken = null
		entity.leaseUntil = null
	}

	fun markFailed(
		message: ClaimedOutboxMessage,
		error: Throwable,
		maxAttempts: Int,
	) {
		val entity = repository.findLocked(message.id) ?: return
		if (entity.status != OutboxStatus.IN_FLIGHT || entity.leaseToken != message.leaseToken) return
		val delaySeconds = minOf(300L, 1L shl minOf(8, message.attempts))
		entity.status = if (message.attempts >= maxAttempts) OutboxStatus.QUARANTINED else OutboxStatus.RETRY
		entity.availableAt = Instant.now().plusSeconds(delaySeconds)
		entity.leaseToken = null
		entity.leaseUntil = null
		entity.lastError = error.message?.take(2000) ?: error.javaClass.name
	}
}
