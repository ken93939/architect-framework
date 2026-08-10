package com.kenkwok.architect.starter.outbox

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.EventPublisher
import com.kenkwok.architect.core.event.ReliableTransaction
import com.kenkwok.architect.core.event.ReliableTransactionContext
import org.springframework.transaction.support.TransactionTemplate

class SpringReliableTransaction(
	private val transactions: TransactionTemplate,
	private val publisher: EventPublisher,
) : ReliableTransaction {
	override fun <T> execute(block: ReliableTransactionContext.() -> T): T =
		transactions.execute {
			block(
				object : ReliableTransactionContext {
					override fun publish(
						destination: String,
						event: EventEnvelope,
					) = publisher.publish(destination, event)
				},
			)
		}
}
