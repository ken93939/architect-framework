package com.kenkwok.architect.example.configuration

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.saga.ChoreographedSagaDefinition
import com.kenkwok.architect.core.saga.SagaActionContext
import com.kenkwok.architect.core.saga.choreographedSaga
import com.kenkwok.architect.example.saga.TicketPurchaseEvent
import com.kenkwok.architect.example.saga.TicketPurchaseState
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.EncoderFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.util.UUID

@Configuration
class TicketPurchaseSagaConfiguration {
	@Bean
	fun ticketPurchaseSaga(): ChoreographedSagaDefinition<TicketPurchaseState> =
		choreographedSaga("ticket-purchase", TicketPurchaseState.STARTED) {
			on<TicketPurchaseEvent.SeatReserved>(TicketPurchaseState.STARTED, TicketPurchaseState.AWAITING_PAYMENT) { _, context ->
				context.emitCommand("payment.commands.v1", "payment.requested")
			}
			on<TicketPurchaseEvent.PaymentAuthorized>(TicketPurchaseState.AWAITING_PAYMENT, TicketPurchaseState.AWAITING_TICKET) { _, context ->
				context.emitCommand("ticket.issuance.commands.v1", "ticket.issue-requested")
			}
			on<TicketPurchaseEvent.PaymentRejected>(TicketPurchaseState.AWAITING_PAYMENT, TicketPurchaseState.RELEASING_SEAT) { _, context ->
				context.requestCompensation("seat.commands.v1", context.command("seat.release-requested"))
			}
			on<TicketPurchaseEvent.TicketIssued>(TicketPurchaseState.AWAITING_TICKET, TicketPurchaseState.COMPLETED)
			on<TicketPurchaseEvent.SeatReleased>(TicketPurchaseState.RELEASING_SEAT, TicketPurchaseState.FAILED)
			deadline(TicketPurchaseState.AWAITING_PAYMENT, Duration.ofMinutes(5), TicketPurchaseState.RELEASING_SEAT) { context ->
				context.requestCompensation("seat.commands.v1", context.command("seat.release-requested"))
			}
			deadline(TicketPurchaseState.AWAITING_TICKET, Duration.ofMinutes(2), TicketPurchaseState.RELEASING_SEAT) { context ->
				context.requestCompensation("payment.commands.v1", context.command("payment.refund-requested"))
				context.requestCompensation("seat.commands.v1", context.command("seat.release-requested"))
			}
		}
}

private fun SagaActionContext.emitCommand(
	destination: String,
	type: String,
) = emit(destination, command(type))

private fun SagaActionContext.command(type: String) =
	EventEnvelope(
		eventType = type,
		schemaVersion = 1,
		aggregateId = sagaId.toString(),
		aggregateVersion = 1,
		producer = "ticketing-example",
		correlationId = correlationId,
		payload = SagaCommandAvro.encode(sagaId),
	)

private object SagaCommandAvro {
	private val schema =
		Schema.Parser().parse(
			"""{"type":"record","name":"TicketSagaCommand","namespace":"com.kenkwok.ticketing.avro","fields":[{"name":"sagaId","type":"string"}]}""",
		)

	fun encode(sagaId: UUID): ByteArray =
		ByteArrayOutputStream().use { output ->
			val record = GenericData.Record(schema).apply { put("sagaId", sagaId.toString()) }
			val encoder = EncoderFactory.get().binaryEncoder(output, null)
			GenericDatumWriter<GenericData.Record>(schema).write(record, encoder)
			encoder.flush()
			output.toByteArray()
		}
}
