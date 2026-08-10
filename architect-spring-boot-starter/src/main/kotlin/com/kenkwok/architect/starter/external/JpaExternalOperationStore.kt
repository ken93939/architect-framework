package com.kenkwok.architect.starter.external

import com.kenkwok.architect.core.external.ExternalCallResult
import com.kenkwok.architect.core.external.ExternalOperation
import com.kenkwok.architect.core.external.ExternalOperationScheduler
import com.kenkwok.architect.core.external.ExternalOperationStatus
import com.kenkwok.architect.starter.security.SensitiveDataProtector
import org.springframework.data.domain.PageRequest
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class ClaimedExternalOperation(
	val operation: ExternalOperation,
	val leaseToken: UUID,
)

/**
 * Persists outbound side effects as durable intents and leases them to workers. Request payloads
 * are protected before storage, and an expired worker lease makes unfinished work claimable by
 * another replica after a crash.
 */
class JpaExternalOperationStore(
	private val repository: ExternalOperationJpaRepository,
	private val protector: SensitiveDataProtector?,
) : ExternalOperationScheduler {
	override fun schedule(
		operationType: String,
		idempotencyKey: String,
		request: ByteArray,
		correlationId: UUID,
	): UUID {
		val existing = repository.findByOperationTypeAndIdempotencyKey(operationType, idempotencyKey)
		if (existing != null) return existing.operationId
		val id = UUID.randomUUID()
		return repository
			.saveAndFlush(
				ExternalOperationEntity(
					operationId = id,
					operationType = operationType,
					idempotencyKey = idempotencyKey,
					requestPayload = protector?.protect("external:$operationType:$idempotencyKey", request) ?: request,
					nextAttemptAt = Instant.now(),
					correlationId = correlationId,
					createdAt = Instant.now(),
					updatedAt = Instant.now(),
				),
			).operationId
	}

	fun claim(
		batchSize: Int,
		leaseDuration: Duration,
	): List<ClaimedExternalOperation> {
		val now = Instant.now()
		val token = UUID.randomUUID()
		return repository
			.findClaimable(
				setOf(ExternalStatus.PENDING, ExternalStatus.RETRYABLE),
				ExternalStatus.IN_PROGRESS,
				now,
				PageRequest.of(0, batchSize),
			).map { entity ->
				entity.status = ExternalStatus.IN_PROGRESS
				entity.attempts++
				entity.leaseToken = token
				entity.leaseUntil = now.plus(leaseDuration)
				entity.updatedAt = now
				ClaimedExternalOperation(entity.toOperation(), token)
			}
	}

	fun finish(
		claimed: ClaimedExternalOperation,
		result: ExternalCallResult,
		maxAttempts: Int,
	) {
		val operation = claimed.operation
		val entity = repository.findById(operation.operationId).orElse(null) ?: return
		if (entity.leaseToken != claimed.leaseToken) return
		when (result) {
			is ExternalCallResult.Succeeded -> {
				entity.status = ExternalStatus.SUCCEEDED
				entity.externalReference = result.externalReference
				entity.lastError = null
			}
			is ExternalCallResult.Retryable -> {
				entity.status = if (operation.attempts >= maxAttempts) ExternalStatus.MANUAL_REVIEW else ExternalStatus.RETRYABLE
				entity.lastError = result.reason.take(2000)
			}
			is ExternalCallResult.Ambiguous -> {
				entity.status = ExternalStatus.MANUAL_REVIEW
				entity.lastError = result.reason.take(2000)
			}
			is ExternalCallResult.Rejected -> {
				entity.status = ExternalStatus.FAILED
				entity.lastError = result.reason.take(2000)
			}
		}
		val delay = minOf(300L, 1L shl minOf(8, operation.attempts))
		entity.nextAttemptAt = Instant.now().plusSeconds(delay)
		entity.leaseToken = null
		entity.leaseUntil = null
		entity.updatedAt = Instant.now()
	}

	private fun ExternalOperationEntity.toOperation() =
		ExternalOperation(
			operationId = operationId,
			operationType = operationType,
			idempotencyKey = idempotencyKey,
			request = protector?.unprotect("external:$operationType:$idempotencyKey", requestPayload) ?: requestPayload,
			status = ExternalOperationStatus.valueOf(status.name),
			attempts = attempts,
			nextAttemptAt = nextAttemptAt,
			correlationId = correlationId,
		)
}
