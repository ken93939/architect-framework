package com.kenkwok.architect.core.reconciliation

data class ReconciliationDecision(
	val action: ReconciliationAction,
	val reason: String,
)
