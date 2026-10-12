package com.kenkwok.architect.starter.saga

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.EventPublisher
import com.kenkwok.architect.core.event.MessageRejectedException
import com.kenkwok.architect.core.saga.ChoreographedSagaDefinition
import com.kenkwok.architect.core.saga.SagaActionContext
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import kotlin.reflect.KClass

/**
 * Applies one saga transition while holding a pessimistic lock on the local saga instance.
 * State changes and commands emitted by the transition are committed together, making duplicate
 * or concurrent event handling deterministic.
 */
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
	): Boolean =
		transactions.execute {
			val entity = lockOrCreate(definition, sagaId, event.correlationId)
			if (entity.correlationId != event.correlationId) {
				throw MessageRejectedException(
					"Event ${event.eventId} correlation ID does not match saga ${definition.name}/$sagaId",
				)
			}
			val state = stateParser(entity.state)
			val transition =
				definition.transitions.singleOrNull { it.eventType == eventClass && it.from == state }
					?: return@execute false
			val context = context(sagaId, event.correlationId)
			transition.action(event, context)
			entity.state = transition.to.toString()
			entity.deadlineAt =
				definition.deadlines
					.firstOrNull { it.state == transition.to }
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
				deadlineAt = definition.deadlines.firstOrNull { it.state == definition.initialState }?.let { Instant.now().plus(it.after) },
				createdAt = Instant.now(),
				updatedAt = Instant.now(),
			),
		)
	}

	private fun context(
		sagaId: UUID,
		correlationId: UUID,
	) = object : SagaActionContext {
		override val sagaId: UUID = sagaId
		override val correlationId: UUID = correlationId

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
}
