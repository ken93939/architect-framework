package com.kenkwok.architect.starter.external

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class ExternalStatus { PENDING, IN_PROGRESS, SUCCEEDED, RETRYABLE, MANUAL_REVIEW, COMPENSATING, COMPENSATED, FAILED }

@Entity
@Table(name = "architect_external_operation")
class ExternalOperationEntity(
	@Id @Column(name = "operation_id") var operationId: UUID = UUID.randomUUID(),
	@Column(name = "operation_type", length = 300) var operationType: String = "",
	@Column(name = "idempotency_key", length = 200) var idempotencyKey: String = "",
	@Column(name = "request_payload") var requestPayload: ByteArray = byteArrayOf(),
	@Enumerated(EnumType.STRING) var status: ExternalStatus = ExternalStatus.PENDING,
	var attempts: Int = 0,
	@Column(name = "next_attempt_at") var nextAttemptAt: Instant = Instant.EPOCH,
	@Column(name = "lease_token") var leaseToken: UUID? = null,
	@Column(name = "lease_until") var leaseUntil: Instant? = null,
	@Column(name = "correlation_id") var correlationId: UUID = UUID(0, 0),
	@Column(name = "external_reference", length = 500) var externalReference: String? = null,
	@Column(name = "last_error", length = 2000) var lastError: String? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "updated_at") var updatedAt: Instant = Instant.EPOCH,
)
