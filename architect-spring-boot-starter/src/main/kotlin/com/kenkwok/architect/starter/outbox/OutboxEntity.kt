package com.kenkwok.architect.starter.outbox

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class OutboxStatus { PENDING, IN_FLIGHT, RETRY, PUBLISHED, QUARANTINED }

@Entity
@Table(name = "architect_outbox")
class OutboxEntity(
	@Id var id: UUID = UUID.randomUUID(),
	var destination: String = "",
	@Column(name = "partition_key") var partitionKey: String = "",
	@Column(name = "aggregate_id") var aggregateId: String = "",
	@Column(name = "aggregate_version") var aggregateVersion: Long = 0,
	@Column(name = "event_type") var eventType: String = "",
	var payload: ByteArray = byteArrayOf(),
	@Enumerated(EnumType.STRING) var status: OutboxStatus = OutboxStatus.PENDING,
	var attempts: Int = 0,
	@Column(name = "available_at") var availableAt: Instant = Instant.EPOCH,
	@Column(name = "lease_token") var leaseToken: UUID? = null,
	@Column(name = "lease_until") var leaseUntil: Instant? = null,
	@Column(name = "last_error") var lastError: String? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "published_at") var publishedAt: Instant? = null,
)
