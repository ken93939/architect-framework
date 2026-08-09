package com.kenkwok.architect.core

import java.time.Instant
import java.util.UUID

fun interface ReliableEventHandler {
	fun handle(event: EventEnvelope)
}

interface EventPublisher {
	fun publish(destination: String, event: EventEnvelope)
}

interface ReliableTransaction {
	fun <T> execute(block: ReliableTransactionContext.() -> T): T
}

interface ReliableTransactionContext {
	fun publish(destination: String, event: EventEnvelope)
}

data class MessageIdentity(
	val consumer: String,
	val eventId: UUID,
	val receivedAt: Instant = Instant.now(),
)

/** Marks handlers whose side effects must be protected by the framework inbox. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class IdempotentHandler

class MessageRejectedException(message: String) : RuntimeException(message)
class IdempotencyConflictException(message: String) : RuntimeException(message)
class OperationInProgressException(message: String) : RuntimeException(message)
