package com.kenkwok.architect.starter.inbox

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import org.springframework.data.domain.Persistable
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
	@EmbeddedId @JvmField final var id: InboxId = InboxId(),
	@Column(name = "event_type") var eventType: String = "",
	@Column(name = "correlation_id") var correlationId: UUID = UUID(0, 0),
	@Column(name = "received_at") var receivedAt: Instant = Instant.EPOCH,
	@Column(name = "processed_at") var processedAt: Instant? = null,
) : Persistable<InboxId> {
	@Transient
	private var newRecord = true

	override fun getId(): InboxId = id

	override fun isNew(): Boolean = newRecord

	@PostLoad
	@PostPersist
	private fun markPersisted() {
		newRecord = false
	}
}
