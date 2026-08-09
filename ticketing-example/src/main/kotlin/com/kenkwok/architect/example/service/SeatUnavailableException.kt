package com.kenkwok.architect.example.service

class SeatUnavailableException(
	seatId: String,
	cause: Throwable,
) : RuntimeException("Seat $seatId is unavailable", cause)
