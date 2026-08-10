package com.kenkwok.architect.starter.reconciliation

import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

class JpaReconciliationCaseStore(
	private val repository: ReconciliationCaseJpaRepository,
	private val transactions: TransactionTemplate,
) {
	fun open(
		reconciler: String,
		subject: Any?,
		reason: String,
	) {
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
