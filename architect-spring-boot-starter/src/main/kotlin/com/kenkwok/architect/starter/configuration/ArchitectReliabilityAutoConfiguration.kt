package com.kenkwok.architect.starter.configuration

import com.kenkwok.architect.core.event.ReliableTransaction
import com.kenkwok.architect.core.external.ReliableExternalOperationAdapter
import com.kenkwok.architect.core.idempotency.IdempotencyExecutor
import com.kenkwok.architect.core.reconciliation.Reconciler
import com.kenkwok.architect.core.saga.ChoreographedSagaDefinition
import com.kenkwok.architect.starter.external.ExternalOperationEntity
import com.kenkwok.architect.starter.external.ExternalOperationJpaRepository
import com.kenkwok.architect.starter.external.ExternalOperationWorker
import com.kenkwok.architect.starter.external.JpaExternalOperationStore
import com.kenkwok.architect.starter.idempotency.IdempotencyEntity
import com.kenkwok.architect.starter.idempotency.IdempotencyJpaRepository
import com.kenkwok.architect.starter.idempotency.JpaIdempotencyExecutor
import com.kenkwok.architect.starter.inbox.InboxEntity
import com.kenkwok.architect.starter.inbox.InboxJpaRepository
import com.kenkwok.architect.starter.inbox.ReliableConsumerExecutor
import com.kenkwok.architect.starter.inbox.ReliableKafkaDispatcher
import com.kenkwok.architect.starter.maintenance.ReliabilityMaintenance
import com.kenkwok.architect.starter.messaging.AvroEventEnvelopeCodec
import com.kenkwok.architect.starter.messaging.EventEnvelopeCodec
import com.kenkwok.architect.starter.outbox.JpaOutboxStore
import com.kenkwok.architect.starter.outbox.OutboxEntity
import com.kenkwok.architect.starter.outbox.OutboxJpaRepository
import com.kenkwok.architect.starter.outbox.OutboxRelay
import com.kenkwok.architect.starter.outbox.SpringReliableTransaction
import com.kenkwok.architect.starter.reconciliation.JpaReconciliationCaseStore
import com.kenkwok.architect.starter.reconciliation.ReconciliationCaseEntity
import com.kenkwok.architect.starter.reconciliation.ReconciliationCaseJpaRepository
import com.kenkwok.architect.starter.reconciliation.ReconciliationRunner
import com.kenkwok.architect.starter.saga.JpaChoreographedSagaExecutor
import com.kenkwok.architect.starter.saga.SagaDeadlineWorker
import com.kenkwok.architect.starter.saga.SagaEntity
import com.kenkwok.architect.starter.saga.SagaJpaRepository
import com.kenkwok.architect.starter.security.AesGcmSensitiveDataProtector
import com.kenkwok.architect.starter.security.EventSigner
import com.kenkwok.architect.starter.security.HmacSha256EventSigner
import com.kenkwok.architect.starter.security.SensitiveDataProtector
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import jakarta.persistence.EntityManagerFactory
import org.apache.kafka.common.TopicPartition
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.AutoConfigureAfter
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration
import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Bean
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.CommonErrorHandler
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.util.backoff.FixedBackOff

/**
 * Registers the framework's JPA stores, reliable messaging boundaries, workers, cryptography,
 * reconciliation, and maintenance when a JPA transaction manager is available. Security controls
 * are enabled by default and deliberately fail startup when required key material is missing.
 */
@AutoConfiguration
@AutoConfigureAfter(HibernateJpaAutoConfiguration::class)
@EnableScheduling
@EnableConfigurationProperties(ArchitectProperties::class)
@EntityScan(
	basePackageClasses = [
		OutboxEntity::class,
		InboxEntity::class,
		IdempotencyEntity::class,
		ExternalOperationEntity::class,
		SagaEntity::class,
		ReconciliationCaseEntity::class,
	],
)
@EnableJpaRepositories(
	basePackageClasses = [
		OutboxJpaRepository::class,
		InboxJpaRepository::class,
		IdempotencyJpaRepository::class,
		ExternalOperationJpaRepository::class,
		SagaJpaRepository::class,
		ReconciliationCaseJpaRepository::class,
	],
)
@ConditionalOnBean(EntityManagerFactory::class, PlatformTransactionManager::class)
class ArchitectReliabilityAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean(MeterRegistry::class)
	fun architectMeterRegistry(): MeterRegistry = SimpleMeterRegistry()

	@Bean
	@ConditionalOnMissingBean
	fun eventEnvelopeCodec(): EventEnvelopeCodec = AvroEventEnvelopeCodec()

	@Bean
	@ConditionalOnMissingBean(EventSigner::class)
	@ConditionalOnProperty(prefix = "architect.reliability.signing", name = ["enabled"], havingValue = "true", matchIfMissing = true)
	fun eventSigner(properties: ArchitectProperties): EventSigner {
		require(properties.signing.keyId.isNotBlank()) { "architect.reliability.signing.key-id is required" }
		require(properties.signing.secret.length >= 32) { "architect.reliability.signing.secret must have at least 32 characters" }
		return HmacSha256EventSigner(properties.signing.secret, properties.signing.keyId)
	}

	@Bean
	@ConditionalOnMissingBean(SensitiveDataProtector::class)
	@ConditionalOnProperty(prefix = "architect.reliability.data-protection", name = ["enabled"], havingValue = "true", matchIfMissing = true)
	fun sensitiveDataProtector(properties: ArchitectProperties): SensitiveDataProtector =
		AesGcmSensitiveDataProtector(properties.dataProtection.keyBase64, properties.dataProtection.keyId)

	@Bean
	fun outboxStore(
		repository: OutboxJpaRepository,
		codec: EventEnvelopeCodec,
		signer: EventSigner?,
	): JpaOutboxStore = JpaOutboxStore(repository, codec, signer)

	@Bean
	fun reliableTransaction(
		transactionManager: PlatformTransactionManager,
		store: JpaOutboxStore,
	): ReliableTransaction = SpringReliableTransaction(TransactionTemplate(transactionManager), store)

	@Bean
	fun reliableConsumerExecutor(
		repository: InboxJpaRepository,
		transactionManager: PlatformTransactionManager,
		signer: EventSigner?,
		meters: MeterRegistry,
		properties: ArchitectProperties,
	): ReliableConsumerExecutor {
		require(!properties.consumer.signatureRequired || signer != null) {
			"Event signatures are required but no EventSigner bean is configured"
		}
		return ReliableConsumerExecutor(
			repository,
			TransactionTemplate(transactionManager),
			signer,
			properties.consumer.signatureRequired,
			meters,
		)
	}

	@Bean
	fun reliableKafkaDispatcher(
		codec: EventEnvelopeCodec,
		consumer: ReliableConsumerExecutor,
	) = ReliableKafkaDispatcher(codec, consumer)

	@Bean
	fun idempotencyExecutor(
		repository: IdempotencyJpaRepository,
		transactionManager: PlatformTransactionManager,
		protector: SensitiveDataProtector?,
		properties: ArchitectProperties,
	): IdempotencyExecutor {
		val claimTransactions =
			TransactionTemplate(transactionManager).apply {
				propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
			}
		return JpaIdempotencyExecutor(
			repository,
			TransactionTemplate(transactionManager),
			claimTransactions,
			protector,
			properties.idempotency.leaseDuration,
		)
	}

	@Bean
	fun externalOperationStore(
		repository: ExternalOperationJpaRepository,
		protector: SensitiveDataProtector?,
	) = JpaExternalOperationStore(repository, protector)

	@Bean
	fun sagaExecutor(
		repository: SagaJpaRepository,
		transactionManager: PlatformTransactionManager,
		store: JpaOutboxStore,
	) = JpaChoreographedSagaExecutor(repository, TransactionTemplate(transactionManager), store)

	@Bean
	@ConditionalOnProperty(prefix = "architect.reliability.saga", name = ["deadlines-enabled"], havingValue = "true", matchIfMissing = true)
	fun sagaDeadlineWorker(
		repository: SagaJpaRepository,
		transactionManager: PlatformTransactionManager,
		store: JpaOutboxStore,
		definitions: List<ChoreographedSagaDefinition<*>>,
		meters: MeterRegistry,
	) = SagaDeadlineWorker(
		repository,
		TransactionTemplate(transactionManager),
		store,
		definitions.associateUniqueBy("saga definition") { it.name },
		meters,
	)

	@Bean
	@ConditionalOnBean(KafkaTemplate::class)
	@ConditionalOnProperty(prefix = "architect.reliability.relay", name = ["enabled"], havingValue = "true", matchIfMissing = true)
	fun outboxRelay(
		store: JpaOutboxStore,
		transactionManager: PlatformTransactionManager,
		kafka: KafkaTemplate<String, ByteArray>,
		codec: EventEnvelopeCodec,
		properties: ArchitectProperties,
		meters: MeterRegistry,
	) = OutboxRelay(store, TransactionTemplate(transactionManager), kafka, codec, properties, meters)

	@Bean
	@ConditionalOnBean(KafkaTemplate::class)
	@ConditionalOnMissingBean(CommonErrorHandler::class)
	fun reliableKafkaErrorHandler(
		kafka: KafkaTemplate<String, ByteArray>,
		properties: ArchitectProperties,
	): CommonErrorHandler {
		val recoverer =
			DeadLetterPublishingRecoverer(kafka) { record, _ ->
				TopicPartition("${record.topic()}-quarantine", record.partition())
			}.apply { setFailIfSendResultIsError(true) }
		return DefaultErrorHandler(
			recoverer,
			FixedBackOff(properties.consumer.retryInterval.toMillis(), properties.consumer.maxRetries),
		)
	}

	@Bean
	@ConditionalOnProperty(
		prefix = "architect.reliability.external-operations",
		name = ["enabled"],
		havingValue = "true",
		matchIfMissing = true,
	)
	fun externalOperationWorker(
		store: JpaExternalOperationStore,
		adapters: List<ReliableExternalOperationAdapter>,
		transactionManager: PlatformTransactionManager,
		properties: ArchitectProperties,
		meters: MeterRegistry,
		cases: JpaReconciliationCaseStore,
	) = ExternalOperationWorker(
		store,
		adapters.associateUniqueBy("external-operation adapter") { it.operationType },
		TransactionTemplate(transactionManager),
		properties,
		meters,
		cases,
	)

	@Bean
	fun reconciliationCaseStore(
		repository: ReconciliationCaseJpaRepository,
		transactionManager: PlatformTransactionManager,
	) = JpaReconciliationCaseStore(repository, TransactionTemplate(transactionManager))

	@Bean
	@ConditionalOnProperty(prefix = "architect.reliability.reconciliation", name = ["enabled"], havingValue = "true", matchIfMissing = true)
	fun reconciliationRunner(
		reconcilers: List<Reconciler<*>>,
		meters: MeterRegistry,
		cases: JpaReconciliationCaseStore,
	) = ReconciliationRunner(reconcilers, meters, cases)

	@Bean
	@ConditionalOnProperty(prefix = "architect.reliability.maintenance", name = ["enabled"], havingValue = "true", matchIfMissing = true)
	fun reliabilityMaintenance(
		outbox: OutboxJpaRepository,
		inbox: InboxJpaRepository,
		idempotency: IdempotencyJpaRepository,
		transactionManager: PlatformTransactionManager,
		properties: ArchitectProperties,
		meters: MeterRegistry,
	) = ReliabilityMaintenance(
		outbox,
		inbox,
		idempotency,
		TransactionTemplate(transactionManager),
		properties,
		meters,
	)
}

private fun <T> List<T>.associateUniqueBy(
	description: String,
	key: (T) -> String,
): Map<String, T> {
	val duplicates = groupingBy(key).eachCount().filterValues { it > 1 }.keys
	require(duplicates.isEmpty()) { "Duplicate $description names: ${duplicates.sorted().joinToString()}" }
	return associateBy(key)
}
