package com.kenkwok.architect.core.saga

/**
 * Immutable state-transition definition for one local participant in a choreographed saga.
 * Runtime state is persisted by the starter; this type contains only deterministic transition
 * and deadline behavior supplied by the application.
 */
class ChoreographedSagaDefinition<S : Any> internal constructor(
	val name: String,
	val initialState: S,
	val transitions: List<SagaTransition<S>>,
	val deadlines: List<SagaDeadline<S>>,
	private val deadlineTransitions: Map<S, S> = emptyMap(),
) {
	fun stateAfterDeadline(state: String): String? =
		deadlineTransitions.entries
			.singleOrNull { it.key.toString() == state }
			?.value
			?.toString()

	fun fireDeadline(
		state: String,
		context: SagaActionContext,
	): Boolean {
		val deadline = deadlines.singleOrNull { it.state.toString() == state } ?: return false
		deadline.action(context)
		return true
	}
}
