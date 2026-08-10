package com.kenkwok.architect.starter.reconciliation

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class ReconciliationCaseStatus { OPEN, IN_PROGRESS, RESOLVED, IGNORED }

@Entity
@Table(name = "architect_reconciliation_case")
class ReconciliationCaseEntity(
	@Id @Column(name = "case_id") var caseId: UUID = UUID.randomUUID(),
	@Column(name = "reconciler_name") var reconcilerName: String = "",
	@Column(name = "subject_key") var subjectKey: String = "",
	@Enumerated(EnumType.STRING) var status: ReconciliationCaseStatus = ReconciliationCaseStatus.OPEN,
	var reason: String = "",
	var owner: String? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "updated_at") var updatedAt: Instant = Instant.EPOCH,
	@Column(name = "resolved_at") var resolvedAt: Instant? = null,
)
