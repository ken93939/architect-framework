package com.kenkwok.architect.starter.security

import java.util.Base64
import javax.crypto.AEADBadTagException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DataProtectionTests {
	private val protector =
		AesGcmSensitiveDataProtector(
			Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }),
			"test-key",
		)

	@Test
	fun `encrypts sensitive values and binds them to their purpose`() {
		val plaintext = "sensitive response".toByteArray()
		val protected = protector.protect("idempotency:key-1", plaintext)

		assertFalse(protected.contentEquals(plaintext))
		assertContentEquals(plaintext, protector.unprotect("idempotency:key-1", protected))
		assertFailsWith<AEADBadTagException> { protector.unprotect("external:key-1", protected) }
	}
}
