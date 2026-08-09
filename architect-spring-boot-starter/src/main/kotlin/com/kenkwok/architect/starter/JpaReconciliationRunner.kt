package com.kenkwok.architect.starter

import com.kenkwok.architect.core.Reconciler
import com.kenkwok.architect.core.ReconciliationAction
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

class JpaReconciliationCaseStore(
	private val repository: ReconciliationCaseJpaRepository,
	private val transactions: TransactionTemplate,
) {
	fun open(reconciler: String, subject: Any?, reason: String) {
		transactions.executeWithoutResult {
			val subjectKey = subject.toString().take(500)
			val openStatuses = setOf(ReconciliationCaseStatus.OPEN, ReconciliationCaseStatus.IN_PROGRESS)
			if (!repository.existsByReconcilerNameAndSubjectKeyAndStatusIn(reconciler, subjectKey, openStatuses)) {
				repository.save(
					ReconciliationCaseEntity(
						reconcilerName = reconciler,
						subjectKey = subjectKey,
						reason = reason.take(2000),
						createdAt = Instant.now(),
						updatedAt = Instant.now(),
					),
				)
			}
		}
	}
}

class ReconciliationRunner(
	private val reconcilers: List<Reconciler<*>>,
	private val meters: MeterRegistry,
	private val cases: JpaReconciliationCaseStore,
) {
	@Scheduled(fixedDelayString = "\${architect.reliability.reconciliation.fixed-delay:1m}")
	fun reconcile() = reconcilers.forEach(::runSafely)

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

	companion object { private val logger = LoggerFactory.getLogger(ReconciliationRunner::class.java) }
}
