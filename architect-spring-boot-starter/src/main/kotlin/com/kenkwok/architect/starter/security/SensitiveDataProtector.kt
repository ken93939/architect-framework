package com.kenkwok.architect.starter.security

interface SensitiveDataProtector {
	fun protect(
		purpose: String,
		plaintext: ByteArray,
	): ByteArray

	fun unprotect(
		purpose: String,
		protected: ByteArray,
	): ByteArray
}
