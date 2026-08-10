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
			val operation = claimed.operation
			val adapter = adapters[operation.operationType]
			val result =
				if (adapter == null) {
					ExternalCallResult.Rejected("No adapter registered for ${operation.operationType}")
				} else {
					runCatching { adapter.invoke(operation) }
						.getOrElse { ExternalCallResult.Ambiguous(it.message ?: it.javaClass.name) }
				}
			val resolved =
				if (result is ExternalCallResult.Ambiguous && adapter != null) {
					runCatching { adapter.lookup(operation) }.getOrElse { result }
				} else {
					result
				}
			transactions.executeWithoutResult { store.finish(claimed, resolved, properties.externalOperations.maxAttempts) }
			meters.counter("architect.external.operation", "type", operation.operationType, "result", resolved.javaClass.simpleName).increment()
			if (resolved is ExternalCallResult.Ambiguous) {
				cases.open("external-operation:${operation.operationType}", operation.operationId, resolved.reason)
				logger.warn("External operation {} requires reconciliation: {}", operation.operationId, resolved.reason)
			}
		}
	}

	companion object {
		private val logger = LoggerFactory.getLogger(ExternalOperationWorker::class.java)
	}
}
