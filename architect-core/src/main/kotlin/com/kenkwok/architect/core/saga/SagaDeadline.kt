package com.kenkwok.architect.core.saga

import java.time.Duration

data class SagaDeadline<S : Any>(
	val state: S,
	val after: Duration,
	val action: (SagaActionContext) -> Unit,
)
