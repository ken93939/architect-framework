package com.kenkwok.architect.starter.external

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.Instant
import java.util.UUID

interface ExternalOperationJpaRepository : JpaRepository<ExternalOperationEntity, UUID> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from ExternalOperationEntity o where o.operationId = :id")
	fun findLocked(id: UUID): ExternalOperationEntity?

	fun findByOperationTypeAndIdempotencyKey(
		operationType: String,
		idempotencyKey: String,
	): ExternalOperationEntity?

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query(
		"""select o from ExternalOperationEntity o where
			(o.status in :ready and o.nextAttemptAt <= :now)
			or (o.status = :inFlight and o.leaseUntil < :now) order by o.createdAt""",
	)
	fun findClaimable(
		ready: Collection<ExternalStatus>,
		inFlight: ExternalStatus,
		now: Instant,
		page: Pageable,
	): List<ExternalOperationEntity>
}
