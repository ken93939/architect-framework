package com.kenkwok.architect.starter.configuration

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("architect.reliability")
data class ArchitectProperties(
	val serviceName: String = "unknown-service",
	val relay: Relay = Relay(),
	val consumer: Consumer = Consumer(),
	val idempotency: Idempotency = Idempotency(),
	val externalOperations: ExternalOperations = ExternalOperations(),
	val saga: Saga = Saga(),
	val reconciliation: Reconciliation = Reconciliation(),
	val maintenance: Maintenance = Maintenance(),
	val signing: Signing = Signing(),
	val dataProtection: DataProtection = DataProtection(),
) {
	init {
		require(serviceName.isNotBlank()) { "architect.reliability.service-name must not be blank" }
	}

	data class Relay(
		val enabled: Boolean = true,
		val batchSize: Int = 100,
		val fixedDelay: Duration = Duration.ofMillis(250),
		val leaseDuration: Duration = Duration.ofSeconds(30),
		val publishTimeout: Duration = Duration.ofSeconds(10),
		val maxAttempts: Int = 20,
	) {
		init {
			require(batchSize > 0) { "relay.batch-size must be positive" }
			require(fixedDelay.isPositive()) { "relay.fixed-delay must be positive" }
			require(leaseDuration.isPositive()) { "relay.lease-duration must be positive" }
			require(publishTimeout.isPositive()) { "relay.publish-timeout must be positive" }
			require(leaseDuration > publishTimeout) { "relay.lease-duration must exceed relay.publish-timeout" }
			require(maxAttempts > 0) { "relay.max-attempts must be positive" }
		}
	}

	data class Consumer(
		val signatureRequired: Boolean = true,
		val retryInterval: Duration = Duration.ofSeconds(1),
		val maxRetries: Long = 8,
	) {
		init {
			require(retryInterval.isPositive()) { "consumer.retry-interval must be positive" }
			require(maxRetries >= 0) { "consumer.max-retries must not be negative" }
		}
	}

	data class Idempotency(
		val leaseDuration: Duration = Duration.ofMinutes(5),
	) {
		init {
			require(leaseDuration.isPositive()) { "idempotency.lease-duration must be positive" }
		}
	}

	data class ExternalOperations(
		val enabled: Boolean = true,
		val batchSize: Int = 25,
		val fixedDelay: Duration = Duration.ofSeconds(1),
		val leaseDuration: Duration = Duration.ofSeconds(30),
		val maxAttempts: Int = 12,
	) {
		init {
			require(batchSize > 0) { "external-operations.batch-size must be positive" }
			require(fixedDelay.isPositive()) { "external-operations.fixed-delay must be positive" }
			require(leaseDuration.isPositive()) { "external-operations.lease-duration must be positive" }
			require(maxAttempts > 0) { "external-operations.max-attempts must be positive" }
		}
	}

	data class Saga(
		val deadlinesEnabled: Boolean = true,
		val deadlineDelay: Duration = Duration.ofSeconds(1),
	) {
		init {
			require(deadlineDelay.isPositive()) { "saga.deadline-delay must be positive" }
		}
	}

	data class Reconciliation(
		val enabled: Boolean = true,
		val fixedDelay: Duration = Duration.ofMinutes(1),
	) {
		init {
			require(fixedDelay.isPositive()) { "reconciliation.fixed-delay must be positive" }
		}
	}

	data class Maintenance(
		val enabled: Boolean = true,
		val fixedDelay: Duration = Duration.ofHours(1),
		val publishedRetention: Duration = Duration.ofDays(7),
		val inboxRetention: Duration = Duration.ofDays(30),
	) {
		init {
			require(fixedDelay.isPositive()) { "maintenance.fixed-delay must be positive" }
			require(publishedRetention.isPositive()) { "maintenance.published-retention must be positive" }
			require(inboxRetention.isPositive()) { "maintenance.inbox-retention must be positive" }
		}
	}

	data class Signing(
		val enabled: Boolean = true,
		val keyId: String = "",
		val secret: String = "",
	)

	data class DataProtection(
		val enabled: Boolean = true,
		val keyId: String = "",
		val keyBase64: String = "",
	)
}
