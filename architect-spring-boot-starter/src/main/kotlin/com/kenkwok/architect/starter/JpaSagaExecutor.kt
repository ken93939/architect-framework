package com.kenkwok.architect.starter

import com.kenkwok.architect.core.ChoreographedSagaDefinition
import com.kenkwok.architect.core.EventEnvelope
import com.kenkwok.architect.core.EventPublisher
import com.kenkwok.architect.core.SagaActionContext
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import kotlin.reflect.KClass

class JpaChoreographedSagaExecutor(
	private val repository: SagaJpaRepository,
	private val transactions: TransactionTemplate,
	private val publisher: EventPublisher,
) {
	fun <S : Any> handle(
		definition: ChoreographedSagaDefinition<S>,
		sagaId: UUID,
		eventClass: KClass<*>,
		event: EventEnvelope,
		stateParser: (String) -> S,
	): Boolean = transactions.execute {
		val entity = lockOrCreate(definition, sagaId, event.correlationId)
		val state = stateParser(entity.state)
		val transition = definition.transitions.singleOrNull { it.eventType == eventClass && it.from == state }
			?: return@execute false
		val context = context(sagaId, event.correlationId)
		transition.action(event, context)
		entity.state = transition.to.toString()
		entity.deadlineAt = definition.deadlines.firstOrNull { it.state == transition.to }
			?.let { Instant.now().plus(it.after) }
		entity.updatedAt = Instant.now()
		true
	}

	private fun <S : Any> lockOrCreate(
		definition: ChoreographedSagaDefinition<S>,
		sagaId: UUID,
		correlationId: UUID,
	): SagaEntity {
		val id = SagaId(definition.name, sagaId)
		val existing = repository.findLocked(id)
		if (existing != null) return existing
		return repository.saveAndFlush(
			SagaEntity(
				id = id,
				correlationId = correlationId,
				state = definition.initialState.toString(),
				createdAt = Instant.now(),
				updatedAt = Instant.now(),
			),
		)
	}

	private fun context(sagaId: UUID, correlationId: UUID) = object : SagaActionContext {
		override val sagaId: UUID = sagaId
		override val correlationId: UUID = correlationId
		override fun emit(destination: String, event: EventEnvelope) = publisher.publish(destination, event)
		override fun requestCompensation(destination: String, event: EventEnvelope) = publisher.publish(destination, event)
	}
}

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
				val context = object : SagaActionContext {
					override val sagaId: UUID = saga.id.sagaId
					override val correlationId: UUID = saga.correlationId
					override fun emit(destination: String, event: EventEnvelope) = publisher.publish(destination, event)
					override fun requestCompensation(destination: String, event: EventEnvelope) = publisher.publish(destination, event)
				}
				if (definition.fireDeadline(saga.state, context)) {
					saga.deadlineAt = null
					saga.updatedAt = Instant.now()
					meters.counter("architect.saga.deadline", "saga", saga.id.sagaName).increment()
				}
			}
		}
	}

	companion object { private val logger = LoggerFactory.getLogger(SagaDeadlineWorker::class.java) }
}
