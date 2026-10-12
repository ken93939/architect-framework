package com.kenkwok.architect.starter.idempotency

import com.kenkwok.architect.core.idempotency.IdempotencyConflictException
import com.kenkwok.architect.core.idempotency.IdempotencyExecutor
import com.kenkwok.architect.core.idempotency.IdempotentResult
import com.kenkwok.architect.core.idempotency.OperationInProgressException
import com.kenkwok.architect.starter.security.SensitiveDataProtector
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * JPA implementation of request idempotency using a short ownership lease transaction.
 * The lease prevents two first requests from executing concurrently; the business result,
 * domain mutation, and response completion then commit atomically in the main transaction.
 */
class JpaIdempotencyExecutor(
	private val repository: IdempotencyJpaRepository,
	private val transactions: TransactionTemplate,
	private val claimTransactions: TransactionTemplate,
	private val protector: SensitiveDataProtector?,
	private val leaseDuration: Duration,
) : IdempotencyExecutor {
	override fun execute(
		key: String,
		requestFingerprint: String,
		retention: Duration,
		operation: () -> IdempotentResult,
	): IdempotentResult {
		require(key.isNotBlank() && key.length in 8..200) { "Idempotency key must contain 8 to 200 nonblank characters" }
		require(requestFingerprint.isNotBlank() && requestFingerprint.length <= 200) {
			"Request fingerprint must contain 1 to 200 characters"
		}
		require(retention > leaseDuration) { "Idempotency retention must exceed the ownership lease duration" }
		return when (val claim = acquire(key, requestFingerprint, retention)) {
			is Claim.Cached -> claim.result
			is Claim.Owned -> executeOwned(key, claim.token, operation)
		}
	}

	private fun acquire(
		key: String,
		fingerprint: String,
		retention: Duration,
	): Claim =
		try {
			acquireOnce(key, fingerprint, retention)
		} catch (_: DataIntegrityViolationException) {
			// Another request won the first-insert race. Its committed claim is now authoritative.
			acquireOnce(key, fingerprint, retention)
		}

	private fun acquireOnce(
		key: String,
		fingerprint: String,
		retention: Duration,
	): Claim =
		claimTransactions.execute {
			val now = Instant.now()
			val existing = repository.findLocked(key)
			if (existing == null) {
				val token = UUID.randomUUID()
				repository.saveAndFlush(
					IdempotencyEntity(
						key = key,
						requestFingerprint = fingerprint,
						ownerToken = token,
						leaseUntil = now.plus(leaseDuration),
						createdAt = now,
						expiresAt = now.plus(retention),
					),
				)
				return@execute Claim.Owned(token)
			}
			validateFingerprint(existing, fingerprint)
			if (existing.status == IdempotencyStatus.COMPLETED) return@execute Claim.Cached(existing.toResult(key))
			if (existing.leaseUntil?.isAfter(now) == true) {
				throw OperationInProgressException("An operation with this idempotency key is in progress")
			}
			val token = UUID.randomUUID()
			existing.ownerToken = token
			existing.leaseUntil = now.plus(leaseDuration)
			existing.expiresAt = now.plus(retention)
			Claim.Owned(token)
		}

	private fun executeOwned(
		key: String,
		token: UUID,
		operation: () -> IdempotentResult,
	): IdempotentResult =
		try {
			transactions.execute {
				val entity = repository.findLocked(key) ?: error("Idempotency claim disappeared for $key")
				check(entity.ownerToken == token) { "Idempotency lease was lost for $key" }
				val result = operation()
				entity.status = IdempotencyStatus.COMPLETED
				entity.responseStatus = result.statusCode
				entity.responseContentType = result.contentType
				entity.responseBody = protector?.protect("idempotency:$key", result.body) ?: result.body
				entity.completedAt = Instant.now()
				entity.ownerToken = null
				entity.leaseUntil = null
				result
			}
		} catch (error: Throwable) {
			claimTransactions.executeWithoutResult {
				repository.findLocked(key)?.takeIf { it.ownerToken == token }?.let(repository::delete)
			}
			throw error
		}

	private fun validateFingerprint(
		entity: IdempotencyEntity,
		fingerprint: String,
	) {
		if (entity.requestFingerprint != fingerprint) {
			throw IdempotencyConflictException("Idempotency key was reused with a different request")
		}
	}

	private fun IdempotencyEntity.toResult(key: String): IdempotentResult {
		val body = requireNotNull(responseBody) { "Completed idempotency record has no response body" }
		return IdempotentResult(
			statusCode = requireNotNull(responseStatus),
			contentType = requireNotNull(responseContentType),
			body = protector?.unprotect("idempotency:$key", body) ?: body,
		)
	}

	private sealed interface Claim {
		data class Owned(
			val token: UUID,
		) : Claim

		data class Cached(
			val result: IdempotentResult,
		) : Claim
	}
}
