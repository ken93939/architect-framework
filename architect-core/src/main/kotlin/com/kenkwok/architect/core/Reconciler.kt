package com.kenkwok.architect.core

interface Reconciler<K> {
	val name: String
	fun candidates(): Sequence<K>
	fun reconcile(key: K): ReconciliationDecision
	fun repair(key: K, decision: ReconciliationDecision) = Unit
}
