package com.kenkwok.architect.starter.external

import com.kenkwok.architect.core.external.ExternalCallResult
import com.kenkwok.architect.core.external.ReliableExternalOperationAdapter
import com.kenkwok.architect.starter.configuration.ArchitectProperties
import com.kenkwok.architect.starter.reconciliation.JpaReconciliationCaseStore
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate

/**
 * Executes external intents without holding a database transaction across the network call.
 * Ambiguous responses trigger status lookup; unresolved outcomes create a reconciliation case
 * instead of risking an unsafe retry.
 */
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
		val operations =
			transactions
				.execute {
					store.claim(properties.externalOperations.batchSize, properties.externalOperations.leaseDuration)
				}.orEmpty()
		operations.forEach { claimed ->
			runCatching { execute(claimed) }
				.onFailure { logger.error("External-operation processing failed operation={}", claimed.operation.operationId, it) }
		}
	}

	private fun execute(claimed: ClaimedExternalOperation) {
		val operation = claimed.operation
		val leaseRenewed =
			runCatching {
				transactions.execute {
					store.renewLease(claimed, properties.externalOperations.leaseDuration)
				} == true
			}.getOrElse { error ->
				logger.warn("External-operation lease renewal failed operation={}", operation.operationId, error)
				return
			}
		if (!leaseRenewed) {
			logger.info("Skipping external operation after lease loss operation={}", operation.operationId)
			return
		}
		val adapter = adapters[operation.operationType]
		val result =
			if (adapter == null) {
				ExternalCallResult.Rejected("No adapter registered for ${operation.operationType}")
			} else {
				runCatching {
					// An expired lease means the previous call may have reached the remote system.
					if (claimed.requiresLookup) adapter.lookup(operation) else adapter.invoke(operation)
				}.getOrElse { ExternalCallResult.Ambiguous("External adapter failed: ${it.javaClass.simpleName}") }
			}
		val resolved =
			if (result is ExternalCallResult.Ambiguous && adapter != null && !claimed.requiresLookup) {
				runCatching { adapter.lookup(operation) }.getOrElse { result }
			} else {
				result
			}
		val recorded =
			transactions.execute {
				if (!store.finish(claimed, resolved, properties.externalOperations.maxAttempts)) return@execute false
				val reason =
					when {
						resolved is ExternalCallResult.Ambiguous -> resolved.reason
						resolved is ExternalCallResult.Rejected -> resolved.reason
						resolved is ExternalCallResult.Retryable && operation.attempts >= properties.externalOperations.maxAttempts -> resolved.reason
						else -> null
					}
				// The case and outcome must survive (or roll back) together.
				if (reason != null) cases.open("external-operation:${operation.operationType}".take(300), operation.operationId, reason)
				true
			} == true
		if (!recorded) return
		meters.counter("architect.external.operation", "type", operation.operationType, "result", resolved.javaClass.simpleName).increment()
		if (resolved is ExternalCallResult.Ambiguous) {
			logger.warn("External operation {} requires reconciliation", operation.operationId)
		}
	}

	companion object {
		private val logger = LoggerFactory.getLogger(ExternalOperationWorker::class.java)
	}
}
