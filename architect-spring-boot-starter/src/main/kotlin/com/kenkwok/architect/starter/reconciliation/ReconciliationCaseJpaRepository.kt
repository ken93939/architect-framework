package com.kenkwok.architect.starter.reconciliation

import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface ReconciliationCaseJpaRepository : JpaRepository<ReconciliationCaseEntity, UUID> {
	fun existsByReconcilerNameAndSubjectKeyAndStatusIn(
		reconcilerName: String,
		subjectKey: String,
		statuses: Collection<ReconciliationCaseStatus>,
	): Boolean
}
