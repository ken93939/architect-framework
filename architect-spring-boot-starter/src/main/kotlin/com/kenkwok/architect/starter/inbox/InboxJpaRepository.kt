package com.kenkwok.architect.starter.inbox

import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant

interface InboxJpaRepository : JpaRepository<InboxEntity, InboxId> {
	fun deleteByProcessedAtBefore(cutoff: Instant): Long
}
