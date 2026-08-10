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
	data class Relay(
		val enabled: Boolean = true,
		val batchSize: Int = 100,
		val fixedDelay: Duration = Duration.ofMillis(250),
		val leaseDuration: Duration = Duration.ofSeconds(30),
		val publishTimeout: Duration = Duration.ofSeconds(10),
		val maxAttempts: Int = 20,
	)

	data class Consumer(
		val signatureRequired: Boolean = true,
		val retryInterval: Duration = Duration.ofSeconds(1),
		val maxRetries: Long = 8,
	)

	data class Idempotency(
		val leaseDuration: Duration = Duration.ofMinutes(5),
	)

	data class ExternalOperations(
		val enabled: Boolean = true,
		val batchSize: Int = 25,
		val fixedDelay: Duration = Duration.ofSeconds(1),
		val leaseDuration: Duration = Duration.ofSeconds(30),
		val maxAttempts: Int = 12,
	)

	data class Saga(
		val deadlinesEnabled: Boolean = true,
		val deadlineDelay: Duration = Duration.ofSeconds(1),
	)

	data class Reconciliation(
		val enabled: Boolean = true,
		val fixedDelay: Duration = Duration.ofMinutes(1),
	)

	data class Maintenance(
		val enabled: Boolean = true,
		val fixedDelay: Duration = Duration.ofHours(1),
		val publishedRetention: Duration = Duration.ofDays(7),
		val inboxRetention: Duration = Duration.ofDays(30),
	)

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
