package com.kenkwok.architect.core

enum class ReconciliationAction { CONSISTENT, REPAIR, RETRY, MANUAL_REVIEW }

data class ReconciliationDecision(
	val action: ReconciliationAction,
	val reason: String,
)

interface Reconciler<K> {
	val name: String
	fun candidates(): Sequence<K>
	fun reconcile(key: K): ReconciliationDecision
	fun repair(key: K, decision: ReconciliationDecision) = Unit
}
