package com.kenkwok.architect.starter

import com.kenkwok.architect.core.EventEnvelope
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumReader
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.DecoderFactory
import org.apache.avro.io.EncoderFactory
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.time.Instant
import java.util.UUID

interface EventEnvelopeCodec {
	fun encode(event: EventEnvelope): ByteArray
	fun decode(bytes: ByteArray): EventEnvelope
}

class AvroEventEnvelopeCodec : EventEnvelopeCodec {
	override fun encode(event: EventEnvelope): ByteArray {
		val record = GenericData.Record(SCHEMA).apply {
			put("eventId", event.eventId.toString())
			put("eventType", event.eventType)
			put("schemaVersion", event.schemaVersion)
			put("aggregateId", event.aggregateId)
			put("aggregateVersion", event.aggregateVersion)
			put("occurredAt", event.occurredAt.toString())
			put("producer", event.producer)
			put("correlationId", event.correlationId.toString())
			put("causationId", event.causationId?.toString())
			put("traceParent", event.traceParent)
			put("contentType", event.contentType)
			put("payload", ByteBuffer.wrap(event.payload))
			put("signature", event.signature)
		}
		return ByteArrayOutputStream().use { output ->
			val encoder = EncoderFactory.get().binaryEncoder(output, null)
			GenericDatumWriter<GenericData.Record>(SCHEMA).write(record, encoder)
			encoder.flush()
			output.toByteArray()
		}
	}

	override fun decode(bytes: ByteArray): EventEnvelope {
		val decoder = DecoderFactory.get().binaryDecoder(bytes, null)
		val record = GenericDatumReader<GenericData.Record>(SCHEMA).read(null, decoder)
		fun string(name: String): String = record[name].toString()
		fun nullableString(name: String): String? = record[name]?.toString()
		val payload = (record["payload"] as ByteBuffer).duplicate().let { buffer ->
			ByteArray(buffer.remaining()).also(buffer::get)
		}
		return EventEnvelope(
			eventId = UUID.fromString(string("eventId")),
			eventType = string("eventType"),
			schemaVersion = record["schemaVersion"] as Int,
			aggregateId = string("aggregateId"),
			aggregateVersion = record["aggregateVersion"] as Long,
			occurredAt = Instant.parse(string("occurredAt")),
			producer = string("producer"),
			correlationId = UUID.fromString(string("correlationId")),
			causationId = nullableString("causationId")?.let(UUID::fromString),
			traceParent = nullableString("traceParent"),
			contentType = string("contentType"),
			payload = payload,
			signature = nullableString("signature"),
		)
	}

	companion object {
		val SCHEMA: Schema = Schema.Parser().parse(
			"""
			{
			  "type":"record","name":"ReliableEventEnvelope","namespace":"com.kenkwok.architect.avro",
			  "fields":[
			    {"name":"eventId","type":"string"},{"name":"eventType","type":"string"},
			    {"name":"schemaVersion","type":"int"},{"name":"aggregateId","type":"string"},
			    {"name":"aggregateVersion","type":"long"},{"name":"occurredAt","type":"string"},
			    {"name":"producer","type":"string"},{"name":"correlationId","type":"string"},
			    {"name":"causationId","type":["null","string"],"default":null},
			    {"name":"traceParent","type":["null","string"],"default":null},
			    {"name":"contentType","type":"string"},{"name":"payload","type":"bytes"},
			    {"name":"signature","type":["null","string"],"default":null}
			  ]
			}
			""".trimIndent(),
		)
	}
}
