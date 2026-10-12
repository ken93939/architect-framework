package com.kenkwok.architect.starter.external

import com.kenkwok.architect.core.external.ExternalCallResult
import com.kenkwok.architect.core.external.ExternalOperation
import com.kenkwok.architect.core.external.ExternalOperationConflictException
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
	val requiresLookup: Boolean = false,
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
		require(operationType.isNotBlank() && operationType.length <= 300) { "operationType must contain 1 to 300 characters" }
		require(idempotencyKey.isNotBlank() && idempotencyKey.length <= 200) {
			"idempotencyKey must contain 1 to 200 characters"
		}
		val existing = repository.findByOperationTypeAndIdempotencyKey(operationType, idempotencyKey)
		if (existing != null) {
			val existingRequest = existing.unprotectedRequest()
			if (!existingRequest.contentEquals(request)) {
				throw ExternalOperationConflictException(
					"External-operation idempotency key was reused with a different request",
				)
			}
			return existing.operationId
		}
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
		require(batchSize > 0) { "batchSize must be positive" }
		require(!leaseDuration.isZero && !leaseDuration.isNegative) { "leaseDuration must be positive" }
		val now = Instant.now()
		val token = UUID.randomUUID()
		return repository
			.findClaimable(
				setOf(ExternalStatus.PENDING, ExternalStatus.RETRYABLE),
				ExternalStatus.IN_PROGRESS,
				now,
				PageRequest.of(0, batchSize),
			).map { entity ->
				val requiresLookup = entity.status == ExternalStatus.IN_PROGRESS
				entity.status = ExternalStatus.IN_PROGRESS
				entity.attempts++
				entity.leaseToken = token
				entity.leaseUntil = now.plus(leaseDuration)
				entity.updatedAt = now
				ClaimedExternalOperation(entity.toOperation(), token, requiresLookup)
			}
	}

	fun renewLease(
		claimed: ClaimedExternalOperation,
		leaseDuration: Duration,
	): Boolean {
		val entity = repository.findLocked(claimed.operation.operationId) ?: return false
		if (entity.status != ExternalStatus.IN_PROGRESS || entity.leaseToken != claimed.leaseToken) return false
		entity.leaseUntil = Instant.now().plus(leaseDuration)
		entity.updatedAt = Instant.now()
		return true
	}

	fun finish(
		claimed: ClaimedExternalOperation,
		result: ExternalCallResult,
		maxAttempts: Int,
	): Boolean {
		val operation = claimed.operation
		val entity = repository.findLocked(operation.operationId) ?: return false
		if (entity.status != ExternalStatus.IN_PROGRESS || entity.leaseToken != claimed.leaseToken) return false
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
		return true
	}

	private fun ExternalOperationEntity.toOperation() =
		ExternalOperation(
			operationId = operationId,
			operationType = operationType,
			idempotencyKey = idempotencyKey,
			request = unprotectedRequest(),
			status = ExternalOperationStatus.valueOf(status.name),
			attempts = attempts,
			nextAttemptAt = nextAttemptAt,
			correlationId = correlationId,
		)

	private fun ExternalOperationEntity.unprotectedRequest(): ByteArray =
		protector?.unprotect("external:$operationType:$idempotencyKey", requestPayload) ?: requestPayload
}
