package com.kenkwok.architect.starter

import com.kenkwok.architect.core.ExternalCallResult
import com.kenkwok.architect.core.ExternalOperation
import com.kenkwok.architect.core.ExternalOperationScheduler
import com.kenkwok.architect.core.ExternalOperationStatus
import com.kenkwok.architect.core.ReliableExternalOperationAdapter
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class ClaimedExternalOperation(val operation: ExternalOperation, val leaseToken: UUID)

class JpaExternalOperationStore(
	private val repository: ExternalOperationJpaRepository,
	private val protector: SensitiveDataProtector?,
) : ExternalOperationScheduler {
	override fun schedule(operationType: String, idempotencyKey: String, request: ByteArray, correlationId: UUID): UUID {
		val existing = repository.findByOperationTypeAndIdempotencyKey(operationType, idempotencyKey)
		if (existing != null) return existing.operationId
		val id = UUID.randomUUID()
		return repository.saveAndFlush(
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

	fun claim(batchSize: Int, leaseDuration: Duration): List<ClaimedExternalOperation> {
		val now = Instant.now()
		val token = UUID.randomUUID()
		return repository.findClaimable(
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

	fun finish(claimed: ClaimedExternalOperation, result: ExternalCallResult, maxAttempts: Int) {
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

	private fun ExternalOperationEntity.toOperation() = ExternalOperation(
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

class ExternalOperationWorker(
	private val store: JpaExternalOperationStore,
	private val adapters: Map<String, ReliableExternalOperationAdapter>,
	private val transactions: TransactionTemplate,
	private val properties: ArchitectProperties,
	private val meters: MeterRegistry,
	private val cases: JpaReconciliationCaseStore,
) {
	@Scheduled(fixedDelayString = "\${architect.reliability.external-operations.fixed-delay:1s}")
	fun executeAvailable() {
		val operations = transactions.execute {
			store.claim(properties.externalOperations.batchSize, properties.externalOperations.leaseDuration)
		}.orEmpty()
		operations.forEach { claimed ->
			val operation = claimed.operation
			val adapter = adapters[operation.operationType]
			val result = if (adapter == null) {
				ExternalCallResult.Rejected("No adapter registered for ${operation.operationType}")
			} else {
				runCatching { adapter.invoke(operation) }
					.getOrElse { ExternalCallResult.Ambiguous(it.message ?: it.javaClass.name) }
			}
			val resolved = if (result is ExternalCallResult.Ambiguous && adapter != null) {
				runCatching { adapter.lookup(operation) }.getOrElse { result }
			} else result
			transactions.executeWithoutResult { store.finish(claimed, resolved, properties.externalOperations.maxAttempts) }
			meters.counter("architect.external.operation", "type", operation.operationType, "result", resolved.javaClass.simpleName).increment()
			if (resolved is ExternalCallResult.Ambiguous) {
				cases.open("external-operation:${operation.operationType}", operation.operationId, resolved.reason)
				logger.warn("External operation {} requires reconciliation: {}", operation.operationId, resolved.reason)
			}
		}
	}

	companion object { private val logger = LoggerFactory.getLogger(ExternalOperationWorker::class.java) }
}
