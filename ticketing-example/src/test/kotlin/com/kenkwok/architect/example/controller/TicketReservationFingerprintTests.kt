package com.kenkwok.architect.example.controller

import com.kenkwok.architect.example.domain.ReserveTicketRequest
import kotlin.test.Test
import kotlin.test.assertNotEquals

class TicketReservationFingerprintTests {
	@Test
	fun `field boundaries cannot collide`() {
		val first = TicketReservationFingerprint.from(ReserveTicketRequest("customer\u001fseat", "1"))
		val second = TicketReservationFingerprint.from(ReserveTicketRequest("customer", "seat\u001f1"))

		assertNotEquals(first, second)
	}
}
