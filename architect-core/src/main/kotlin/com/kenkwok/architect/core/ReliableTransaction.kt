package com.kenkwok.architect.core

interface ReliableTransaction {
	fun <T> execute(block: ReliableTransactionContext.() -> T): T
}
