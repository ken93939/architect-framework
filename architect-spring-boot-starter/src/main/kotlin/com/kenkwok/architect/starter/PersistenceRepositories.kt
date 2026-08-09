package com.kenkwok.architect.starter

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.Instant
import java.util.UUID

interface OutboxJpaRepository : JpaRepository<OutboxEntity, UUID> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query(
		"""select o from OutboxEntity o where
			(o.status in :ready and o.availableAt <= :now and (o.leaseUntil is null or o.leaseUntil < :now))
			or (o.status = :inFlight and o.leaseUntil < :now) order by o.createdAt""",
	)
	fun findClaimable(ready: Collection<OutboxStatus>, inFlight: OutboxStatus, now: Instant, page: Pageable): List<OutboxEntity>

	fun deleteByStatusAndPublishedAtBefore(status: OutboxStatus, cutoff: Instant): Long
}

interface InboxJpaRepository : JpaRepository<InboxEntity, InboxId> {
	fun deleteByProcessedAtBefore(cutoff: Instant): Long
}

interface IdempotencyJpaRepository : JpaRepository<IdempotencyEntity, String> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from IdempotencyEntity i where i.key = :key")
	fun findLocked(key: String): IdempotencyEntity?

	fun deleteByExpiresAtBefore(cutoff: Instant): Long
}

interface SagaJpaRepository : JpaRepository<SagaEntity, SagaId> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from SagaEntity s where s.id = :id")
	fun findLocked(id: SagaId): SagaEntity?

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select s from SagaEntity s where s.deadlineAt <= :now order by s.deadlineAt")
	fun findDue(now: Instant, page: Pageable): List<SagaEntity>
}

interface ExternalOperationJpaRepository : JpaRepository<ExternalOperationEntity, UUID> {
	fun findByOperationTypeAndIdempotencyKey(operationType: String, idempotencyKey: String): ExternalOperationEntity?

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query(
		"""select o from ExternalOperationEntity o where
			(o.status in :ready and o.nextAttemptAt <= :now)
			or (o.status = :inFlight and o.leaseUntil < :now) order by o.createdAt""",
	)
	fun findClaimable(ready: Collection<ExternalStatus>, inFlight: ExternalStatus, now: Instant, page: Pageable): List<ExternalOperationEntity>
}

interface ReconciliationCaseJpaRepository : JpaRepository<ReconciliationCaseEntity, UUID> {
	fun existsByReconcilerNameAndSubjectKeyAndStatusIn(
		reconcilerName: String,
		subjectKey: String,
		statuses: Collection<ReconciliationCaseStatus>,
	): Boolean
}
