package com.kenkwok.architect.core

import kotlin.reflect.KClass

data class SagaTransition<S : Any>(
	val eventType: KClass<*>,
	val from: S,
	val to: S,
	val action: (EventEnvelope, SagaActionContext) -> Unit,
)
