package com.kenkwok.architect.core.event

import java.time.Instant
import java.util.UUID

/** Transport-neutral metadata carried by every framework event. */
data class EventEnvelope(
	val eventId: UUID = UUID.randomUUID(),
	val eventType: String,
	val schemaVersion: Int,
	val aggregateId: String,
	val aggregateVersion: Long,
	val occurredAt: Instant = Instant.now(),
	val producer: String,
	val correlationId: UUID,
	val causationId: UUID? = null,
	val traceParent: String? = null,
	val contentType: String = AVRO_CONTENT_TYPE,
	val payload: ByteArray,
	val signature: String? = null,
) {
	init {
		require(eventType.isNotBlank() && eventType.length <= 500) { "eventType must contain 1 to 500 characters" }
		require(schemaVersion > 0) { "schemaVersion must be positive" }
		require(aggregateId.isNotBlank() && aggregateId.length <= 500) { "aggregateId must contain 1 to 500 characters" }
		require(aggregateVersion >= 0) { "aggregateVersion must not be negative" }
		require(producer.isNotBlank() && producer.length <= 500) { "producer must contain 1 to 500 characters" }
		require(contentType.isNotBlank() && contentType.length <= 200) { "contentType must contain 1 to 200 characters" }
		require(traceParent == null || traceParent.length <= 512) { "traceParent must not exceed 512 characters" }
	}

	override fun equals(other: Any?): Boolean =
		this === other ||
			other is EventEnvelope &&
			eventId == other.eventId &&
			eventType == other.eventType &&
			schemaVersion == other.schemaVersion &&
			aggregateId == other.aggregateId &&
			aggregateVersion == other.aggregateVersion &&
			occurredAt == other.occurredAt &&
			producer == other.producer &&
			correlationId == other.correlationId &&
			causationId == other.causationId &&
			traceParent == other.traceParent &&
			contentType == other.contentType &&
			payload.contentEquals(other.payload) &&
			signature == other.signature

	override fun hashCode(): Int = 31 * eventId.hashCode() + payload.contentHashCode()

	companion object {
		const val AVRO_CONTENT_TYPE = "application/avro"
	}
}
