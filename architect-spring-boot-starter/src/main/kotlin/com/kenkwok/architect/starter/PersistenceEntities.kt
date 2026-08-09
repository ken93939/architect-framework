package com.kenkwok.architect.starter

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.io.Serializable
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

@Embeddable
data class InboxId(
	@Column(name = "consumer_name") var consumerName: String = "",
	@Column(name = "event_id") var eventId: UUID = UUID(0, 0),
) : Serializable

@Entity
@Table(name = "architect_inbox")
class InboxEntity(
	@EmbeddedId var id: InboxId = InboxId(),
	@Column(name = "event_type") var eventType: String = "",
	@Column(name = "correlation_id") var correlationId: UUID = UUID(0, 0),
	@Column(name = "received_at") var receivedAt: Instant = Instant.EPOCH,
	@Column(name = "processed_at") var processedAt: Instant? = null,
)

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

@Embeddable
data class SagaId(
	@Column(name = "saga_name") var sagaName: String = "",
	@Column(name = "saga_id") var sagaId: UUID = UUID(0, 0),
) : Serializable

@Entity
@Table(name = "architect_saga")
class SagaEntity(
	@EmbeddedId var id: SagaId = SagaId(),
	@Column(name = "correlation_id") var correlationId: UUID = UUID(0, 0),
	var state: String = "",
	@Version var version: Long = 0,
	@Column(name = "deadline_at") var deadlineAt: Instant? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "updated_at") var updatedAt: Instant = Instant.EPOCH,
)

enum class ExternalStatus { PENDING, IN_PROGRESS, SUCCEEDED, RETRYABLE, MANUAL_REVIEW, COMPENSATING, COMPENSATED, FAILED }

@Entity
@Table(name = "architect_external_operation")
class ExternalOperationEntity(
	@Id @Column(name = "operation_id") var operationId: UUID = UUID.randomUUID(),
	@Column(name = "operation_type") var operationType: String = "",
	@Column(name = "idempotency_key") var idempotencyKey: String = "",
	@Column(name = "request_payload") var requestPayload: ByteArray = byteArrayOf(),
	@Enumerated(EnumType.STRING) var status: ExternalStatus = ExternalStatus.PENDING,
	var attempts: Int = 0,
	@Column(name = "next_attempt_at") var nextAttemptAt: Instant = Instant.EPOCH,
	@Column(name = "lease_token") var leaseToken: UUID? = null,
	@Column(name = "lease_until") var leaseUntil: Instant? = null,
	@Column(name = "correlation_id") var correlationId: UUID = UUID(0, 0),
	@Column(name = "external_reference") var externalReference: String? = null,
	@Column(name = "last_error") var lastError: String? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "updated_at") var updatedAt: Instant = Instant.EPOCH,
)

enum class ReconciliationCaseStatus { OPEN, IN_PROGRESS, RESOLVED, IGNORED }

@Entity
@Table(name = "architect_reconciliation_case")
class ReconciliationCaseEntity(
	@Id @Column(name = "case_id") var caseId: UUID = UUID.randomUUID(),
	@Column(name = "reconciler_name") var reconcilerName: String = "",
	@Column(name = "subject_key") var subjectKey: String = "",
	@Enumerated(EnumType.STRING) var status: ReconciliationCaseStatus = ReconciliationCaseStatus.OPEN,
	var reason: String = "",
	var owner: String? = null,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "updated_at") var updatedAt: Instant = Instant.EPOCH,
	@Column(name = "resolved_at") var resolvedAt: Instant? = null,
)
