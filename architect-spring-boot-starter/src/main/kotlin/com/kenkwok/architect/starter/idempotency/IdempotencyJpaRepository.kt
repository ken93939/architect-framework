package com.kenkwok.architect.starter.idempotency

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query

interface IdempotencyJpaRepository : JpaRepository<IdempotencyEntity, String> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from IdempotencyEntity i where i.key = :key")
	fun findLocked(key: String): IdempotencyEntity?

	fun deleteByExpiresAtBefore(cutoff: java.time.Instant): Long
}
