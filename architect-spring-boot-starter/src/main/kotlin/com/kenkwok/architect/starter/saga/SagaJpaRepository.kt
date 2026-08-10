package com.kenkwok.architect.starter.saga

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.Instant

interface SagaJpaRepository : JpaRepository<SagaEntity, SagaId> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from SagaEntity s where s.id = :id")
	fun findLocked(id: SagaId): SagaEntity?

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select s from SagaEntity s where s.deadlineAt <= :now order by s.deadlineAt")
	fun findDue(
		now: Instant,
		page: Pageable,
	): List<SagaEntity>
}
