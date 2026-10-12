package com.kenkwok.architect.example.saga

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.saga.ChoreographedSagaDefinition
import com.kenkwok.architect.starter.inbox.ReliableKafkaDispatcher
import com.kenkwok.architect.starter.saga.JpaChoreographedSagaExecutor
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component
import java.util.UUID
import kotlin.reflect.KClass

/** Routes ticketing events through inbox deduplication before applying local saga transitions. */
@Component
class TicketPurchaseSagaListeners(
	private val dispatcher: ReliableKafkaDispatcher,
	private val executor: JpaChoreographedSagaExecutor,
	private val definition: ChoreographedSagaDefinition<TicketPurchaseState>,
) {
	@KafkaListener(topics = ["ticket.reservation.v1"], groupId = CONSUMER)
	fun seatReserved(value: ByteArray) = handle(value, "ticket.reserved", TicketPurchaseEvent.SeatReserved::class)

	@KafkaListener(topics = ["payment.events.v1"], groupId = CONSUMER)
	fun payment(value: ByteArray) =
		dispatcher.dispatch(CONSUMER, value) { event ->
			when (event.eventType) {
				"payment.authorized" -> transition(event, TicketPurchaseEvent.PaymentAuthorized::class)
				"payment.rejected" -> transition(event, TicketPurchaseEvent.PaymentRejected::class)
				else -> error("Unsupported payment event ${event.eventType}")
			}
		}

	@KafkaListener(topics = ["ticket.issuance.events.v1"], groupId = CONSUMER)
	fun issued(value: ByteArray) = handle(value, "ticket.issued", TicketPurchaseEvent.TicketIssued::class)

	@KafkaListener(topics = ["seat.events.v1"], groupId = CONSUMER)
	fun released(value: ByteArray) = handle(value, "seat.released", TicketPurchaseEvent.SeatReleased::class)

	private fun handle(
		value: ByteArray,
		expectedType: String,
		eventClass: KClass<*>,
	) = dispatcher.dispatch(CONSUMER, value) { event ->
		require(event.eventType == expectedType) { "Expected $expectedType but received ${event.eventType}" }
		transition(event, eventClass)
	}

	private fun transition(
		event: EventEnvelope,
		eventClass: KClass<*>,
	) {
		val applied =
			executor.handle(
				definition,
				UUID.fromString(event.aggregateId),
				eventClass,
				event,
				TicketPurchaseState::valueOf,
			)
		check(applied) { "Saga transition unavailable for event ${event.eventId}; retry or reconcile its order" }
	}

	companion object {
		private const val CONSUMER = "ticket-purchase-saga"
	}
}
