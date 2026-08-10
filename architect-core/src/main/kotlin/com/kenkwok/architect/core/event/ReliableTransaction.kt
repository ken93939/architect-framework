package com.kenkwok.architect.core.event

/**
 * Runs local business changes and every event published through the supplied context in one
 * database transaction. A returned value means both domain state and outbox rows committed;
 * an exception rolls both back.
 */
interface ReliableTransaction {
	fun <T> execute(block: ReliableTransactionContext.() -> T): T
}
