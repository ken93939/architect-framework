package com.kenkwok.architect.core

data class ReconciliationDecision(
	val action: ReconciliationAction,
	val reason: String,
)
