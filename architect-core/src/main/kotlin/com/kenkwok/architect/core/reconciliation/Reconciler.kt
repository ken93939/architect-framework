package com.kenkwok.architect.core.reconciliation

/**
 * Compares authoritative internal and external state after asynchronous processing.
 * Implementations may repair only known-safe drift; ambiguous differences should return
 * [ReconciliationAction.MANUAL_REVIEW].
 */
interface Reconciler<K> {
	val name: String

	fun candidates(): Sequence<K>

	fun reconcile(key: K): ReconciliationDecision

	fun repair(
		key: K,
		decision: ReconciliationDecision,
	) = Unit
}
