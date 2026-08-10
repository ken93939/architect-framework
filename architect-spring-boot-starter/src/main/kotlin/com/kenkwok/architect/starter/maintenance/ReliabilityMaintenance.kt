package com.kenkwok.architect.starter.maintenance

import com.kenkwok.architect.starter.configuration.ArchitectProperties
import com.kenkwok.architect.starter.idempotency.IdempotencyJpaRepository
import com.kenkwok.architect.starter.inbox.InboxJpaRepository
import com.kenkwok.architect.starter.outbox.OutboxJpaRepository
import com.kenkwok.architect.starter.outbox.OutboxStatus
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

class ReliabilityMaintenance(
	private val outbox: OutboxJpaRepository,
	private val inbox: InboxJpaRepository,
	private val idempotency: IdempotencyJpaRepository,
	private val transactions: TransactionTemplate,
	private val properties: ArchitectProperties,
	private val meters: MeterRegistry,
) {
	@Scheduled(fixedDelayString = "\${architect.reliability.maintenance.fixed-delay:1h}")
	fun purgeExpiredRecords() {
		transactions.executeWithoutResult {
			val outboxCount =
				outbox.deleteByStatusAndPublishedAtBefore(
					OutboxStatus.PUBLISHED,
					Instant.now().minus(properties.maintenance.publishedRetention),
				)
			val inboxCount = inbox.deleteByProcessedAtBefore(Instant.now().minus(properties.maintenance.inboxRetention))
			val idempotencyCount = idempotency.deleteByExpiresAtBefore(Instant.now())
			meters.counter("architect.maintenance.deleted", "table", "outbox").increment(outboxCount.toDouble())
			meters.counter("architect.maintenance.deleted", "table", "inbox").increment(inboxCount.toDouble())
			meters.counter("architect.maintenance.deleted", "table", "idempotency").increment(idempotencyCount.toDouble())
		}
	}
}
