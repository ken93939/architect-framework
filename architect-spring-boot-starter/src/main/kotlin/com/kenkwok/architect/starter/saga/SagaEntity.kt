package com.kenkwok.architect.starter.saga

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.io.Serializable
import java.time.Instant
import java.util.UUID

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
