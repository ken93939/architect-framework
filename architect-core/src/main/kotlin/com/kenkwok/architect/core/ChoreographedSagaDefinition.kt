package com.kenkwok.architect.core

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
