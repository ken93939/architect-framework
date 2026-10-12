package com.kenkwok.architect.starter.reconciliation

import com.kenkwok.architect.core.reconciliation.Reconciler
import com.kenkwok.architect.core.reconciliation.ReconciliationAction
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled

/**
 * Periodically runs application reconcilers, records metrics, applies explicitly safe repairs,
 * and persists ambiguous drift for operator review.
 */
class ReconciliationRunner(
	private val reconcilers: List<Reconciler<*>>,
	private val meters: MeterRegistry,
	private val cases: JpaReconciliationCaseStore,
) {
	@Scheduled(fixedDelayString = "\${architect.reliability.reconciliation.fixed-delay:1m}")
	fun reconcile() =
		reconcilers.forEach { reconciler ->
			runCatching { runSafely(reconciler) }
				.onFailure { logger.error("Reconciler {} failed while discovering candidates", reconciler.name, it) }
		}

	@Suppress("UNCHECKED_CAST")
	private fun runSafely(untyped: Reconciler<*>) {
		val reconciler = untyped as Reconciler<Any?>
		reconciler.candidates().forEach { key ->
			runCatching {
				val decision = reconciler.reconcile(key)
				meters.counter("architect.reconciliation", "name", reconciler.name, "action", decision.action.name).increment()
				if (decision.action == ReconciliationAction.REPAIR || decision.action == ReconciliationAction.RETRY) {
					reconciler.repair(key, decision)
				}
				if (decision.action == ReconciliationAction.MANUAL_REVIEW) {
					cases.open(reconciler.name, key, decision.reason)
					logger.warn("Reconciliation {} requires manual review for {}: {}", reconciler.name, key, decision.reason)
				}
			}.onFailure { logger.error("Reconciliation {} failed for {}", reconciler.name, key, it) }
		}
	}

	companion object {
		private val logger = LoggerFactory.getLogger(ReconciliationRunner::class.java)
	}
}
