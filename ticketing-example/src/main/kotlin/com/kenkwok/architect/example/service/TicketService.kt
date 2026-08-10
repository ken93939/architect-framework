package com.kenkwok.architect.example.service

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.ReliableTransaction
import com.kenkwok.architect.example.domain.ReserveTicketRequest
import com.kenkwok.architect.example.domain.TicketReservation
import com.kenkwok.architect.example.domain.TicketReservationEntity
import com.kenkwok.architect.example.repository.TicketReservationRepository
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.EncoderFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.UUID

/** Demonstrates committing a JPA aggregate and its `ticket.reserved` outbox event atomically. */
@Service
class TicketService(
	private val repository: TicketReservationRepository,
	private val reliableTransaction: ReliableTransaction,
) {
	fun reserve(
		request: ReserveTicketRequest,
		correlationId: UUID,
	): TicketReservation =
		reliableTransaction.execute {
			require(request.customerId.isNotBlank()) { "customerId must not be blank" }
			require(request.seatId.isNotBlank()) { "seatId must not be blank" }
			val entity =
				TicketReservationEntity(
					customerId = request.customerId,
					seatId = request.seatId,
					createdAt = Instant.now(),
					updatedAt = Instant.now(),
				)
			try {
				repository.saveAndFlush(entity)
			} catch (error: DataIntegrityViolationException) {
				throw SeatUnavailableException(request.seatId, error)
			}
			val reservation = entity.toView()
			publish(
				"ticket.reservation.v1",
				EventEnvelope(
					eventType = "ticket.reserved",
					schemaVersion = 1,
					aggregateId = reservation.ticketId.toString(),
					aggregateVersion = entity.version,
					producer = "ticketing-example",
					correlationId = correlationId,
					payload = TicketEventAvro.encode(reservation),
				),
			)
			reservation
		}
}

private object TicketEventAvro {
	private val schema =
		Schema.Parser().parse(
			"""{"type":"record","name":"TicketReserved","namespace":"com.kenkwok.ticketing.avro","fields":[{"name":"ticketId","type":"string"},{"name":"customerId","type":"string"},{"name":"seatId","type":"string"},{"name":"status","type":"string"}]}""",
		)

	fun encode(ticket: TicketReservation): ByteArray =
		ByteArrayOutputStream().use { output ->
			val record =
				GenericData.Record(schema).apply {
					put("ticketId", ticket.ticketId.toString())
					put("customerId", ticket.customerId)
					put("seatId", ticket.seatId)
					put("status", ticket.status)
				}
			val encoder = EncoderFactory.get().binaryEncoder(output, null)
			GenericDatumWriter<GenericData.Record>(schema).write(record, encoder)
			encoder.flush()
			output.toByteArray()
		}
}
