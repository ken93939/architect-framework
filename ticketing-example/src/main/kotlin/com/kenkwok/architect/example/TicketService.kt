package com.kenkwok.architect.example

import com.kenkwok.architect.core.EventEnvelope
import com.kenkwok.architect.core.ReliableTransaction
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.EncoderFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Service
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.UUID

data class ReserveTicketRequest(val customerId: String, val seatId: String)
data class TicketReservation(val ticketId: UUID, val customerId: String, val seatId: String, val status: String)

@Entity
@Table(name = "ticket_reservation")
class TicketReservationEntity(
	@Id @Column(name = "ticket_id") var ticketId: UUID = UUID.randomUUID(),
	@Column(name = "customer_id") var customerId: String = "",
	@Column(name = "seat_id") var seatId: String = "",
	var status: String = "RESERVED",
	@Version var version: Long = 0,
	@Column(name = "created_at") var createdAt: Instant = Instant.EPOCH,
	@Column(name = "updated_at") var updatedAt: Instant = Instant.EPOCH,
) {
	fun toView() = TicketReservation(ticketId, customerId, seatId, status)
}

interface TicketReservationRepository : JpaRepository<TicketReservationEntity, UUID>

@Service
class TicketService(
	private val repository: TicketReservationRepository,
	private val reliableTransaction: ReliableTransaction,
) {
	fun reserve(request: ReserveTicketRequest, correlationId: UUID): TicketReservation = reliableTransaction.execute {
		require(request.customerId.isNotBlank()) { "customerId must not be blank" }
		require(request.seatId.isNotBlank()) { "seatId must not be blank" }
		val entity = TicketReservationEntity(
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

class SeatUnavailableException(seatId: String, cause: Throwable) : RuntimeException("Seat $seatId is unavailable", cause)

private object TicketEventAvro {
	private val schema = Schema.Parser().parse(
		"""{"type":"record","name":"TicketReserved","namespace":"com.kenkwok.ticketing.avro","fields":[{"name":"ticketId","type":"string"},{"name":"customerId","type":"string"},{"name":"seatId","type":"string"},{"name":"status","type":"string"}]}""",
	)

	fun encode(ticket: TicketReservation): ByteArray = ByteArrayOutputStream().use { output ->
		val record = GenericData.Record(schema).apply {
			put("ticketId", ticket.ticketId.toString()); put("customerId", ticket.customerId)
			put("seatId", ticket.seatId); put("status", ticket.status)
		}
		val encoder = EncoderFactory.get().binaryEncoder(output, null)
		GenericDatumWriter<GenericData.Record>(schema).write(record, encoder)
		encoder.flush()
		output.toByteArray()
	}
}
