package com.kenkwok.architect.starter

import com.kenkwok.architect.core.EventEnvelope
import com.kenkwok.architect.core.EventPublisher
import com.kenkwok.architect.core.ReliableTransaction
import com.kenkwok.architect.core.ReliableTransactionContext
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
