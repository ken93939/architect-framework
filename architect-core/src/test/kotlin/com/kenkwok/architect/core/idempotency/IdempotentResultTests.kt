package com.kenkwok.architect.core.idempotency

import kotlin.test.Test
import kotlin.test.assertFailsWith

class IdempotentResultTests {
	@Test
	fun `rejects invalid cached HTTP metadata`() {
		assertFailsWith<IllegalArgumentException> { IdempotentResult(99, "application/json", byteArrayOf()) }
		assertFailsWith<IllegalArgumentException> { IdempotentResult(200, " ", byteArrayOf()) }
		assertFailsWith<IllegalArgumentException> { IdempotentResult(200, "x".repeat(201), byteArrayOf()) }
	}
}
