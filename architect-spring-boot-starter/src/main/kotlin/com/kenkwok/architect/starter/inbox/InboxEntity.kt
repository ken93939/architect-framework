package com.kenkwok.architect.starter.inbox

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.Table
import java.io.Serializable
import java.time.Instant
import java.util.UUID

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
