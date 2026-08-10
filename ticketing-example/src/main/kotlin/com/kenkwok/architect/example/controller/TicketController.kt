package com.kenkwok.architect.example.controller

import com.kenkwok.architect.core.idempotency.IdempotencyExecutor
import com.kenkwok.architect.core.idempotency.IdempotentResult
import com.kenkwok.architect.example.domain.ReserveTicketRequest
import com.kenkwok.architect.example.service.TicketService
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.ObjectMapper
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat
import java.util.UUID

@RestController
@RequestMapping("/api/tickets")
class TicketController(
	private val service: TicketService,
	private val idempotency: IdempotencyExecutor,
	private val objectMapper: ObjectMapper,
) {
	@PostMapping("/reservations")
	fun reserve(
		@RequestHeader("Idempotency-Key") idempotencyKey: String,
		@RequestHeader("X-Correlation-Id", required = false) correlationHeader: String?,
		@RequestBody request: ReserveTicketRequest,
	): ResponseEntity<ByteArray> {
		val correlationId = correlationHeader?.let(UUID::fromString) ?: UUID.randomUUID()
		val fingerprint = sha256("${request.customerId}\u001f${request.seatId}")
		val result =
			idempotency.execute(idempotencyKey, fingerprint, Duration.ofHours(24)) {
				val reservation = service.reserve(request, correlationId)
				IdempotentResult(201, MediaType.APPLICATION_JSON_VALUE, objectMapper.writeValueAsBytes(reservation))
			}
		return ResponseEntity
			.status(result.statusCode)
			.header("X-Correlation-Id", correlationId.toString())
			.contentType(MediaType.parseMediaType(result.contentType))
			.body(result.body)
	}

	private fun sha256(value: String): String =
		HexFormat.of().formatHex(
			MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8)),
		)
}
