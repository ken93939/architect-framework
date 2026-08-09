package com.kenkwok.architect.example.domain

import java.util.UUID

data class TicketReservation(
	val ticketId: UUID,
	val customerId: String,
	val seatId: String,
	val status: String,
)
