package com.kenkwok.architect.core.saga

import com.kenkwok.architect.core.event.EventEnvelope
import kotlin.reflect.KClass

data class SagaTransition<S : Any>(
	val eventType: KClass<*>,
	val from: S,
	val to: S,
	val action: (EventEnvelope, SagaActionContext) -> Unit,
)
