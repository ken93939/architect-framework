package com.kenkwok.architect.example.domain

data class ReserveTicketRequest(
	val customerId: String,
	val seatId: String,
)
