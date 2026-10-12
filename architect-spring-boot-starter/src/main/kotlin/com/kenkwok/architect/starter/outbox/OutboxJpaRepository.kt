package com.kenkwok.architect.starter.outbox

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
	@Query("select o from OutboxEntity o where o.id = :id")
	fun findLocked(id: UUID): OutboxEntity?

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query(
		"""select o from OutboxEntity o where
			(o.status in :ready and o.availableAt <= :now and (o.leaseUntil is null or o.leaseUntil < :now))
			or (o.status = :inFlight and o.leaseUntil < :now) order by o.createdAt""",
	)
	fun findClaimable(
		ready: Collection<OutboxStatus>,
		inFlight: OutboxStatus,
		now: Instant,
		page: Pageable,
	): List<OutboxEntity>

	fun deleteByStatusAndPublishedAtBefore(
		status: OutboxStatus,
		cutoff: Instant,
	): Long
}
