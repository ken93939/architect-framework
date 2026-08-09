package com.kenkwok.architect.example.controller

import com.kenkwok.architect.example.service.SeatUnavailableException
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class TicketErrorHandler {
	@ExceptionHandler(SeatUnavailableException::class)
	fun unavailable(error: SeatUnavailableException) =
		ResponseEntity
			.status(HttpStatus.CONFLICT)
			.contentType(MediaType.APPLICATION_PROBLEM_JSON)
			.body(mapOf("title" to "Seat unavailable", "detail" to error.message))
}
