package com.kenkwok.architect.core.saga

import com.kenkwok.architect.core.event.EventEnvelope
import java.time.Duration
import kotlin.reflect.KClass

/**
 * Typed DSL for declaring event-driven transitions and compensating deadlines.
 * A definition rejects duplicate event transitions from the same state at startup.
 */
class ChoreographedSagaBuilder<S : Any>(
	private val name: String,
	private val initialState: S,
) {
	private val transitions = mutableListOf<SagaTransition<S>>()
	private val deadlines = mutableListOf<SagaDeadline<S>>()
	private val deadlineTransitions = mutableMapOf<S, S>()

	inline fun <reified E : Any> on(
		from: S,
		to: S,
		noinline action: (EventEnvelope, SagaActionContext) -> Unit = { _, _ -> },
	) {
		on(E::class, from, to, action)
	}

	fun on(
		eventType: KClass<*>,
		from: S,
		to: S,
		action: (EventEnvelope, SagaActionContext) -> Unit,
	) {
		require(transitions.none { it.eventType == eventType && it.from == from }) {
			"Duplicate saga transition for ${eventType.qualifiedName} from $from"
		}
		transitions += SagaTransition(eventType, from, to, action)
	}

	fun deadline(
		state: S,
		after: Duration,
		action: (SagaActionContext) -> Unit,
	) {
		require(!after.isNegative && !after.isZero) { "Saga deadline must be positive" }
		require(deadlines.none { it.state == state }) { "Duplicate saga deadline for state $state" }
		deadlines += SagaDeadline(state, after, action)
	}

	fun build(): ChoreographedSagaDefinition<S> {
		require(name.isNotBlank() && name.length <= 300) { "Saga name must contain 1 to 300 characters" }
		require(transitions.isNotEmpty()) { "Saga $name must define at least one transition" }
		val states =
			listOf(initialState) + transitions.flatMap { listOf(it.from, it.to) } + deadlines.map { it.state } + deadlineTransitions.values
		require(states.all { it.toString().isNotBlank() && it.toString().length <= 200 }) {
			"Saga state names must contain 1 to 200 characters"
		}
		val reachableDeadlineStates = transitions.mapTo(mutableSetOf(initialState)) { it.to } + deadlineTransitions.values
		require(deadlines.all { it.state in reachableDeadlineStates }) { "Saga deadline targets an unreachable state" }
		return ChoreographedSagaDefinition(name, initialState, transitions.toList(), deadlines.toList(), deadlineTransitions.toMap())
	}

	/** Moves to [to] atomically with timeout commands, preventing late success from resuming the old state. */
	fun deadline(
		state: S,
		after: Duration,
		to: S,
		action: (SagaActionContext) -> Unit,
	) {
		deadline(state, after, action)
		deadlineTransitions[state] = to
	}
}

fun <S : Any> choreographedSaga(
	name: String,
	initialState: S,
	configure: ChoreographedSagaBuilder<S>.() -> Unit,
): ChoreographedSagaDefinition<S> = ChoreographedSagaBuilder(name, initialState).apply(configure).build()
