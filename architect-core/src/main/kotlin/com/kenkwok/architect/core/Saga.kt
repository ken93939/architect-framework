package com.kenkwok.architect.core

import java.time.Duration
import java.util.UUID
import kotlin.reflect.KClass

data class SagaTransition<S : Any>(
	val eventType: KClass<*>,
	val from: S,
	val to: S,
	val action: (EventEnvelope, SagaActionContext) -> Unit,
)

interface SagaActionContext {
	val sagaId: UUID
	val correlationId: UUID
	fun emit(destination: String, event: EventEnvelope)
	fun requestCompensation(destination: String, event: EventEnvelope)
}

data class SagaDeadline<S : Any>(
	val state: S,
	val after: Duration,
	val action: (SagaActionContext) -> Unit,
)

class ChoreographedSagaDefinition<S : Any> internal constructor(
	val name: String,
	val initialState: S,
	val transitions: List<SagaTransition<S>>,
	val deadlines: List<SagaDeadline<S>>,
) {
	fun fireDeadline(state: String, context: SagaActionContext): Boolean {
		val deadline = deadlines.singleOrNull { it.state.toString() == state } ?: return false
		deadline.action(context)
		return true
	}
}

class ChoreographedSagaBuilder<S : Any>(private val name: String, private val initialState: S) {
	private val transitions = mutableListOf<SagaTransition<S>>()
	private val deadlines = mutableListOf<SagaDeadline<S>>()

	inline fun <reified E : Any> on(
		from: S,
		to: S,
		noinline action: (EventEnvelope, SagaActionContext) -> Unit = { _, _ -> },
	) {
		on(E::class, from, to, action)
	}

	fun on(eventType: KClass<*>, from: S, to: S, action: (EventEnvelope, SagaActionContext) -> Unit) {
		require(transitions.none { it.eventType == eventType && it.from == from }) {
			"Duplicate saga transition for ${eventType.qualifiedName} from $from"
		}
		transitions += SagaTransition(eventType, from, to, action)
	}

	fun deadline(state: S, after: Duration, action: (SagaActionContext) -> Unit) {
		require(!after.isNegative && !after.isZero) { "Saga deadline must be positive" }
		deadlines += SagaDeadline(state, after, action)
	}

	fun build(): ChoreographedSagaDefinition<S> {
		require(transitions.isNotEmpty()) { "Saga $name must define at least one transition" }
		return ChoreographedSagaDefinition(name, initialState, transitions.toList(), deadlines.toList())
	}
}

fun <S : Any> choreographedSaga(
	name: String,
	initialState: S,
	configure: ChoreographedSagaBuilder<S>.() -> Unit,
): ChoreographedSagaDefinition<S> = ChoreographedSagaBuilder(name, initialState).apply(configure).build()
