package com.kenkwok.architect.example.controller

import com.kenkwok.architect.example.domain.ReserveTicketRequest
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.HexFormat

/** Produces an unambiguous, versioned fingerprint for reservation idempotency. */
internal object TicketReservationFingerprint {
	fun from(request: ReserveTicketRequest): String {
		val canonical =
			ByteArrayOutputStream().use { bytes ->
				DataOutputStream(bytes).use { output ->
					output.writeField("ticket-reservation:v1")
					output.writeField(request.customerId)
					output.writeField(request.seatId)
				}
				bytes.toByteArray()
			}
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical))
	}

	private fun DataOutputStream.writeField(value: String) {
		val encoded = value.toByteArray(StandardCharsets.UTF_8)
		writeInt(encoded.size)
		write(encoded)
	}
}
