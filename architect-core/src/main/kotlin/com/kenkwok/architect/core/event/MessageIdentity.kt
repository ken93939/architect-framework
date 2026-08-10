package com.kenkwok.architect.core.event

import java.time.Instant
import java.util.UUID

data class MessageIdentity(
	val consumer: String,
	val eventId: UUID,
	val receivedAt: Instant = Instant.now(),
)
