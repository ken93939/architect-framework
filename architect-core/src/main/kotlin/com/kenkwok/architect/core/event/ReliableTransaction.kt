package com.kenkwok.architect.core.event

/**
 * Runs local business changes and every event published through the supplied context in one
 * database transaction. When this call starts the transaction, returning means it committed.
 * When it joins an application's existing transaction, that outer transaction decides commit
 * or rollback. Exceptions roll back the work; do not catch and ignore them inside the block.
 * Keep network calls outside this block and persist external-operation intents instead.
 */
interface ReliableTransaction {
	fun <T> execute(block: ReliableTransactionContext.() -> T): T
}
