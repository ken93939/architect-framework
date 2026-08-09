package com.kenkwok.architect.example

import com.kenkwok.architect.core.ChoreographedSagaDefinition
import com.kenkwok.architect.core.EventEnvelope
import com.kenkwok.architect.core.SagaActionContext
import com.kenkwok.architect.core.choreographedSaga
import com.kenkwok.architect.starter.JpaChoreographedSagaExecutor
import com.kenkwok.architect.starter.ReliableKafkaDispatcher
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.EncoderFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.util.UUID

enum class TicketPurchaseState { STARTED, AWAITING_PAYMENT, AWAITING_TICKET, RELEASING_SEAT, COMPLETED, FAILED }
class SeatReserved
class PaymentAuthorized
class PaymentRejected
class TicketIssued
class SeatReleased

@Configuration
class TicketPurchaseSagaConfiguration {
	@Bean
	fun ticketPurchaseSaga(): ChoreographedSagaDefinition<TicketPurchaseState> =
		choreographedSaga("ticket-purchase", TicketPurchaseState.STARTED) {
			on<SeatReserved>(TicketPurchaseState.STARTED, TicketPurchaseState.AWAITING_PAYMENT) { _, context ->
				context.emitCommand("payment.commands.v1", "payment.requested")
			}
			on<PaymentAuthorized>(TicketPurchaseState.AWAITING_PAYMENT, TicketPurchaseState.AWAITING_TICKET) { _, context ->
				context.emitCommand("ticket.issuance.commands.v1", "ticket.issue-requested")
			}
			on<PaymentRejected>(TicketPurchaseState.AWAITING_PAYMENT, TicketPurchaseState.RELEASING_SEAT) { _, context ->
				context.requestCompensation("seat.commands.v1", context.command("seat.release-requested"))
			}
			on<TicketIssued>(TicketPurchaseState.AWAITING_TICKET, TicketPurchaseState.COMPLETED)
			on<SeatReleased>(TicketPurchaseState.RELEASING_SEAT, TicketPurchaseState.FAILED)
			deadline(TicketPurchaseState.AWAITING_PAYMENT, Duration.ofMinutes(5)) { context ->
				context.requestCompensation("seat.commands.v1", context.command("seat.release-requested"))
			}
			deadline(TicketPurchaseState.AWAITING_TICKET, Duration.ofMinutes(2)) { context ->
				context.requestCompensation("payment.commands.v1", context.command("payment.refund-requested"))
				context.requestCompensation("seat.commands.v1", context.command("seat.release-requested"))
			}
		}
}

@Component
class TicketPurchaseSagaListeners(
	private val dispatcher: ReliableKafkaDispatcher,
	private val executor: JpaChoreographedSagaExecutor,
	private val definition: ChoreographedSagaDefinition<TicketPurchaseState>,
) {
	@KafkaListener(topics = ["ticket.reservation.v1"], groupId = CONSUMER)
	fun seatReserved(value: ByteArray) = handle(value, "ticket.reserved", SeatReserved::class)

	@KafkaListener(topics = ["payment.events.v1"], groupId = CONSUMER)
	fun payment(value: ByteArray) = dispatcher.dispatch(CONSUMER, value) { event ->
		when (event.eventType) {
			"payment.authorized" -> transition(event, PaymentAuthorized::class)
			"payment.rejected" -> transition(event, PaymentRejected::class)
			else -> error("Unsupported payment event ${event.eventType}")
		}
	}

	@KafkaListener(topics = ["ticket.issuance.events.v1"], groupId = CONSUMER)
	fun issued(value: ByteArray) = handle(value, "ticket.issued", TicketIssued::class)

	@KafkaListener(topics = ["seat.events.v1"], groupId = CONSUMER)
	fun released(value: ByteArray) = handle(value, "seat.released", SeatReleased::class)

	private fun handle(value: ByteArray, expectedType: String, eventClass: kotlin.reflect.KClass<*>) =
		dispatcher.dispatch(CONSUMER, value) { event ->
			require(event.eventType == expectedType) { "Expected $expectedType but received ${event.eventType}" }
			transition(event, eventClass)
		}

	private fun transition(event: EventEnvelope, eventClass: kotlin.reflect.KClass<*>) {
		executor.handle(
			definition, UUID.fromString(event.aggregateId), eventClass, event, TicketPurchaseState::valueOf,
		)
	}

	companion object { private const val CONSUMER = "ticket-purchase-saga" }
}

private fun SagaActionContext.emitCommand(destination: String, type: String) = emit(destination, command(type))

private fun SagaActionContext.command(type: String) = EventEnvelope(
	eventType = type,
	schemaVersion = 1,
	aggregateId = sagaId.toString(),
	aggregateVersion = 1,
	producer = "ticketing-example",
	correlationId = correlationId,
	payload = SagaCommandAvro.encode(sagaId),
)

private object SagaCommandAvro {
	private val schema = Schema.Parser().parse(
		"""{"type":"record","name":"TicketSagaCommand","namespace":"com.kenkwok.ticketing.avro","fields":[{"name":"sagaId","type":"string"}]}""",
	)

	fun encode(sagaId: UUID): ByteArray = ByteArrayOutputStream().use { output ->
		val record = GenericData.Record(schema).apply { put("sagaId", sagaId.toString()) }
		val encoder = EncoderFactory.get().binaryEncoder(output, null)
		GenericDatumWriter<GenericData.Record>(schema).write(record, encoder)
		encoder.flush()
		output.toByteArray()
	}
}
