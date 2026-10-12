package com.kenkwok.architect.starter.saga

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.EventPublisher
import com.kenkwok.architect.core.saga.ChoreographedSagaDefinition
import com.kenkwok.architect.core.saga.SagaActionContext
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

/**
 * Claims expired saga deadlines and emits their compensation commands in the same transaction
 * that clears the deadline. A rollback leaves the deadline due so another pass can retry it.
 */
class SagaDeadlineWorker(
	private val repository: SagaJpaRepository,
	private val transactions: TransactionTemplate,
	private val publisher: EventPublisher,
	private val definitions: Map<String, ChoreographedSagaDefinition<*>>,
	private val meters: MeterRegistry,
) {
	@Scheduled(fixedDelayString = "\${architect.reliability.saga.deadline-delay:1s}")
	fun fireDueDeadlines() {
		transactions.executeWithoutResult {
			repository.findDue(Instant.now(), PageRequest.of(0, 50)).forEach { saga ->
				val definition = definitions[saga.id.sagaName]
				if (definition == null) {
					logger.error("No saga definition named {} is registered for due saga {}", saga.id.sagaName, saga.id.sagaId)
					return@forEach
				}
				val context =
					object : SagaActionContext {
						override val sagaId: UUID = saga.id.sagaId
						override val correlationId: UUID = saga.correlationId

						override fun emit(
							destination: String,
							event: EventEnvelope,
						) {
							require(event.correlationId == correlationId) { "Emitted event must retain the saga correlation ID" }
							publisher.publish(destination, event)
						}

						override fun requestCompensation(
							destination: String,
							event: EventEnvelope,
						) = emit(destination, event)
					}
				if (definition.fireDeadline(saga.state, context)) {
					val nextState = definition.stateAfterDeadline(saga.state)
					if (nextState != null) saga.state = nextState
					saga.deadlineAt =
						nextState?.let { state ->
							definition.deadlines.firstOrNull { it.state.toString() == state }?.let { Instant.now().plus(it.after) }
						}
					saga.updatedAt = Instant.now()
					meters.counter("architect.saga.deadline", "saga", saga.id.sagaName).increment()
				}
			}
		}
	}

	companion object {
		private val logger = LoggerFactory.getLogger(SagaDeadlineWorker::class.java)
	}
}
