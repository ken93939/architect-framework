package com.kenkwok.architect.starter.idempotency

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class IdempotencyStatus { IN_PROGRESS, COMPLETED }

@Entity
@Table(name = "architect_idempotency")
class IdempotencyEntity(
	@Id @Column(name = "idempotency_key") var key: String = "",
	@Column(name = "request_fingerprint") var requestFingerprint: String = "",
	@Enumerated(EnumType.STRING) var status: IdempotencyStatus = IdempotencyStatus.IN_PROGRESS,
	@Column(name = "response_status") var responseStatus: Int? = null,
	@Column(name = "response_content_type") var responseContentType: String? = null,
	@Column(name = "response_body") var responseBody: ByteArray? = null,
	@Column(name = "owner_token") var ownerToken: UUID? = null,
	@Column(name = "lease_until") var leaseUntil: Instant? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "completed_at") var completedAt: Instant? = null,
	@Column(name = "expires_at") var expiresAt: Instant = Instant.EPOCH,
)
