package com.kenkwok.architect.example.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.util.UUID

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
