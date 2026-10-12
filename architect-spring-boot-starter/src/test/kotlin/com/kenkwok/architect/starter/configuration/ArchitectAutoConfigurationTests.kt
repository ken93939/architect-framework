package com.kenkwok.architect.starter.configuration

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.MessageRejectedException
import com.kenkwok.architect.core.event.ReliableTransaction
import com.kenkwok.architect.core.external.ExternalCallResult
import com.kenkwok.architect.core.external.ExternalOperation
import com.kenkwok.architect.core.external.ExternalOperationConflictException
import com.kenkwok.architect.core.external.ReliableExternalOperationAdapter
import com.kenkwok.architect.core.idempotency.IdempotencyConflictException
import com.kenkwok.architect.core.idempotency.IdempotencyExecutor
import com.kenkwok.architect.core.idempotency.IdempotentResult
import com.kenkwok.architect.core.saga.choreographedSaga
import com.kenkwok.architect.starter.external.ExternalOperationJpaRepository
import com.kenkwok.architect.starter.external.ExternalOperationWorker
import com.kenkwok.architect.starter.external.ExternalStatus
import com.kenkwok.architect.starter.external.JpaExternalOperationStore
import com.kenkwok.architect.starter.idempotency.JpaIdempotencyExecutor
import com.kenkwok.architect.starter.inbox.InboxEntity
import com.kenkwok.architect.starter.inbox.InboxId
import com.kenkwok.architect.starter.inbox.InboxJpaRepository
import com.kenkwok.architect.starter.inbox.ReliableKafkaDispatcher
import com.kenkwok.architect.starter.messaging.EventEnvelopeCodec
import com.kenkwok.architect.starter.outbox.JpaOutboxStore
import com.kenkwok.architect.starter.outbox.OutboxJpaRepository
import com.kenkwok.architect.starter.outbox.OutboxStatus
import com.kenkwok.architect.starter.reconciliation.JpaReconciliationCaseStore
import com.kenkwok.architect.starter.reconciliation.ReconciliationCaseJpaRepository
import com.kenkwok.architect.starter.saga.JpaChoreographedSagaExecutor
import com.kenkwok.architect.starter.saga.SagaDeadlineWorker
import com.kenkwok.architect.starter.saga.SagaEntity
import com.kenkwok.architect.starter.saga.SagaId
import com.kenkwok.architect.starter.saga.SagaJpaRepository
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArchitectAutoConfigurationTests {
	private val runner =
		ApplicationContextRunner()
			.withConfiguration(
				AutoConfigurations.of(
					DataSourceAutoConfiguration::class.java,
					HibernateJpaAutoConfiguration::class.java,
					TransactionAutoConfiguration::class.java,
					ArchitectReliabilityAutoConfiguration::class.java,
				),
			).withPropertyValues(
				"spring.datasource.url=jdbc:h2:mem:autoconfig;DB_CLOSE_DELAY=-1",
				"spring.jpa.hibernate.ddl-auto=create-drop",
				"architect.reliability.signing.enabled=false",
				"architect.reliability.consumer.signature-required=false",
				"architect.reliability.data-protection.enabled=false",
				"architect.reliability.relay.enabled=false",
				"architect.reliability.external-operations.enabled=false",
				"architect.reliability.reconciliation.enabled=false",
				"architect.reliability.maintenance.enabled=false",
				"architect.reliability.saga.deadlines-enabled=false",
			)

	@Test
	fun `creates JPA reliability primitives`() {
		runner.run { context ->
			check(context.startupFailure == null) { context.startupFailure.toString() }
			context.getBean(ReliableKafkaDispatcher::class.java)
			context.getBean(JpaOutboxStore::class.java)
			context.getBean(JpaIdempotencyExecutor::class.java)
			context.getBean(MeterRegistry::class.java)
		}
	}

	@Test
	fun `rolls domain state and outbox back together`() {
		runner.run { context ->
			val transaction = context.getBean(ReliableTransaction::class.java)
			val sagas = context.getBean(SagaJpaRepository::class.java)
			val outbox = context.getBean(OutboxJpaRepository::class.java)

			runCatching {
				transaction.execute {
					sagas.save(saga())
					publish("ticket.events", event())
					error("simulated failure")
				}
			}
			assertEquals(0, sagas.count())
			assertEquals(0, outbox.count())
		}
	}

	@Test
	fun `commits domain state and outbox together`() {
		runner.run { context ->
			val transaction = context.getBean(ReliableTransaction::class.java)
			val sagas = context.getBean(SagaJpaRepository::class.java)
			val outbox = context.getBean(OutboxJpaRepository::class.java)
			transaction.execute {
				sagas.save(saga())
				publish("ticket.events", event())
			}
			assertEquals(1, sagas.count())
			assertEquals(1, outbox.count())
		}
	}

	@Test
	fun `returns a cached JPA idempotency result and rejects fingerprint reuse`() {
		runner.run { context ->
			val executor = context.getBean(IdempotencyExecutor::class.java)
			val executions = AtomicInteger()
			val first =
				executor.execute("request-123", "fingerprint-a", Duration.ofHours(1)) {
					executions.incrementAndGet()
					IdempotentResult(201, "text/plain", "created".toByteArray())
				}
			val duplicate =
				executor.execute("request-123", "fingerprint-a", Duration.ofHours(1)) {
					error("duplicate operation must not run")
				}

			assertEquals(first, duplicate)
			assertEquals(1, executions.get())
			assertFailsWith<IdempotencyConflictException> {
				executor.execute("request-123", "fingerprint-b", Duration.ofHours(1)) {
					IdempotentResult(200, "text/plain", byteArrayOf())
				}
			}
		}
	}

	@Test
	fun `deduplicates JPA inbox delivery before invoking the handler`() {
		runner.run { context ->
			val dispatcher = context.getBean(ReliableKafkaDispatcher::class.java)
			val codec = context.getBean(EventEnvelopeCodec::class.java)
			val handled = AtomicInteger()
			val bytes = codec.encode(event())

			assertTrue(dispatcher.dispatch("test-consumer", bytes) { handled.incrementAndGet() })
			assertFalse(dispatcher.dispatch("test-consumer", bytes) { handled.incrementAndGet() })
			assertEquals(1, handled.get())
		}
	}

	@Test
	fun `rolls inbox record back when the handler fails`() {
		runner.run { context ->
			val dispatcher = context.getBean(ReliableKafkaDispatcher::class.java)
			val codec = context.getBean(EventEnvelopeCodec::class.java)
			val inbox = context.getBean(InboxJpaRepository::class.java)

			assertFailsWith<IllegalStateException> {
				dispatcher.dispatch("failing-consumer", codec.encode(event())) { error("handler failed") }
			}
			assertEquals(0, inbox.count())
		}
	}

	@Test
	fun `rejects unsigned consumption when signatures are required`() {
		runner
			.withPropertyValues("architect.reliability.consumer.signature-required=true")
			.run { context ->
				assertTrue(context.startupFailure != null)
			}
	}

	@Test
	fun `uses enqueue time instead of untrusted event time for outbox availability`() {
		runner.run { context ->
			val transaction = context.getBean(ReliableTransaction::class.java)
			val outbox = context.getBean(OutboxJpaRepository::class.java)
			val before = Instant.now()
			transaction.execute {
				publish("ticket.events", event().copy(occurredAt = before.plus(Duration.ofDays(30))))
			}

			val persisted = outbox.findAll().single()
			assertTrue(!persisted.availableAt.isBefore(before))
			assertTrue(persisted.availableAt.isBefore(before.plus(Duration.ofMinutes(1))))
		}
	}

	@Test
	fun `stale outbox owner cannot overwrite a newer lease`() {
		runner.run { context ->
			val transaction = context.getBean(ReliableTransaction::class.java)
			val outbox = context.getBean(OutboxJpaRepository::class.java)
			val store = context.getBean(JpaOutboxStore::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			transaction.execute { publish("ticket.events", event()) }
			val claimed = database.execute { store.claim(1, Duration.ofSeconds(30)).single() }
			val newerToken = UUID.randomUUID()
			database.executeWithoutResult {
				outbox.findLocked(claimed.id)!!.leaseToken = newerToken
			}

			database.executeWithoutResult { store.markFailed(claimed, IllegalStateException("late failure"), 3) }

			val persisted = outbox.findById(claimed.id).orElseThrow()
			assertEquals(OutboxStatus.IN_FLIGHT, persisted.status)
			assertEquals(newerToken, persisted.leaseToken)
		}
	}

	@Test
	fun `retries a failed idempotent operation after releasing its claim`() {
		runner.run { context ->
			val executor = context.getBean(IdempotencyExecutor::class.java)
			assertFailsWith<IllegalStateException> {
				executor.execute("request-failure", "fingerprint", Duration.ofHours(1)) { error("failed") }
			}

			val result =
				executor.execute("request-failure", "fingerprint", Duration.ofHours(1)) {
					IdempotentResult(201, "text/plain", "retried".toByteArray())
				}
			assertEquals("retried", result.body.decodeToString())
		}
	}

	@Test
	fun `rejects idempotency retention shorter than its ownership lease`() {
		runner.run { context ->
			val executor = context.getBean(IdempotencyExecutor::class.java)
			assertFailsWith<IllegalArgumentException> {
				executor.execute("request-short", "fingerprint", Duration.ofMinutes(1)) {
					IdempotentResult(200, "text/plain", byteArrayOf())
				}
			}
		}
	}

	@Test
	fun `external operation key cannot be reused with another request`() {
		runner.run { context ->
			val store = context.getBean(JpaExternalOperationStore::class.java)
			val key = "external-key"
			val operationId = store.schedule("payment", key, byteArrayOf(1), UUID.randomUUID())
			val duplicateId = store.schedule("payment", key, byteArrayOf(1), UUID.randomUUID())
			assertEquals(operationId, duplicateId)

			assertFailsWith<ExternalOperationConflictException> {
				store.schedule("payment", key, byteArrayOf(2), UUID.randomUUID())
			}
		}
	}

	@Test
	fun `stale external operation owner cannot record an outcome`() {
		runner.run { context ->
			val store = context.getBean(JpaExternalOperationStore::class.java)
			val repository = context.getBean(ExternalOperationJpaRepository::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val operationId = store.schedule("payment", "external-lease", byteArrayOf(1), UUID.randomUUID())
			val claimed = database.execute { store.claim(1, Duration.ofSeconds(30)).single() }
			val newerToken = UUID.randomUUID()
			database.executeWithoutResult { repository.findLocked(operationId)!!.leaseToken = newerToken }

			database.executeWithoutResult {
				store.finish(claimed, ExternalCallResult.Succeeded("remote-1"), 3)
			}

			val persisted = repository.findById(operationId).orElseThrow()
			assertEquals(ExternalStatus.IN_PROGRESS, persisted.status)
			assertEquals(newerToken, persisted.leaseToken)
		}
	}

	@Test
	fun `saga rejects a correlation ID change`() {
		runner.run { context ->
			val executor = context.getBean(JpaChoreographedSagaExecutor::class.java)
			val sagaId = UUID.randomUUID()
			val correlationId = UUID.randomUUID()
			val definition =
				choreographedSaga("correlation-test", TestSagaState.STARTED) {
					on<FirstSagaEvent>(TestSagaState.STARTED, TestSagaState.MIDDLE)
					on<SecondSagaEvent>(TestSagaState.MIDDLE, TestSagaState.COMPLETED)
				}
			executor.handle(definition, sagaId, FirstSagaEvent::class, event(correlationId), TestSagaState::valueOf)

			assertFailsWith<MessageRejectedException> {
				executor.handle(
					definition,
					sagaId,
					SecondSagaEvent::class,
					event(UUID.randomUUID()),
					TestSagaState::valueOf,
				)
			}
		}
	}

	@Test
	fun `reusing an event ID cannot replace a committed outbox event`() {
		runner.run { context ->
			val transaction = context.getBean(ReliableTransaction::class.java)
			val repository = context.getBean(OutboxJpaRepository::class.java)
			val original = event()
			transaction.execute { publish("ticket.events", original) }
			assertFailsWith<DataIntegrityViolationException> {
				transaction.execute { publish("changed.events", original.copy(payload = byteArrayOf(9))) }
			}
			assertEquals("ticket.events", repository.findById(original.eventId).orElseThrow().destination)
			assertEquals(1, repository.count())
		}
	}

	@Test
	fun `new inbox insert cannot merge into a previously committed receipt`() {
		runner.run { context ->
			val repository = context.getBean(InboxJpaRepository::class.java)
			val id = InboxId("insert-race", UUID.randomUUID())
			repository.saveAndFlush(InboxEntity(id, "original", UUID.randomUUID(), Instant.now()))
			assertFailsWith<DataIntegrityViolationException> {
				repository.saveAndFlush(InboxEntity(id, "replacement", UUID.randomUUID(), Instant.now()))
			}
			assertEquals("original", repository.findById(id).orElseThrow().eventType)
		}
	}

	@Test
	fun `damaged outbox record is quarantined while healthy events remain claimable`() {
		runner.run { context ->
			val transaction = context.getBean(ReliableTransaction::class.java)
			val repository = context.getBean(OutboxJpaRepository::class.java)
			val store = context.getBean(JpaOutboxStore::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val damaged = event()
			val healthy = event()
			transaction.execute {
				publish("ticket.events", damaged)
				publish("ticket.events", healthy)
			}
			database.executeWithoutResult { repository.findLocked(damaged.eventId)!!.payload = byteArrayOf() }
			val claims = database.execute { store.claim(10, Duration.ofSeconds(30)) }
			assertEquals(listOf(healthy.eventId), claims.map { it.id })
			assertEquals(OutboxStatus.QUARANTINED, repository.findById(damaged.eventId).orElseThrow().status)
		}
	}

	@Test
	fun `external outcome rolls back if its review case cannot be persisted`() {
		runner.run { context ->
			val store = context.getBean(JpaExternalOperationStore::class.java)
			val repository = context.getBean(ExternalOperationJpaRepository::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val id = store.schedule("missing-adapter", "case-write-failure", byteArrayOf(1), UUID.randomUUID())
			val cases = org.mockito.Mockito.mock(JpaReconciliationCaseStore::class.java)
			org.mockito.Mockito
				.doThrow(IllegalStateException("Case store unavailable"))
				.`when`(
					cases,
				).open(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString())
			ExternalOperationWorker(
				store,
				emptyMap(),
				database,
				context.getBean(ArchitectProperties::class.java),
				context.getBean(MeterRegistry::class.java),
				cases,
			).executeAvailable()
			assertEquals(ExternalStatus.IN_PROGRESS, repository.findById(id).orElseThrow().status)
		}
	}

	@Test
	fun `recovered external call looks up status before any new invocation`() {
		runner.run { context ->
			val store = context.getBean(JpaExternalOperationStore::class.java)
			val repository = context.getBean(ExternalOperationJpaRepository::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val id = store.schedule("payment", "recovered-payment", byteArrayOf(1), UUID.randomUUID())
			database.executeWithoutResult {
				store.claim(1, Duration.ofSeconds(30))
				repository.findLocked(id)!!.leaseUntil = Instant.now().minusSeconds(1)
			}
			val lookups = AtomicInteger()
			val adapter =
				object : ReliableExternalOperationAdapter {
					override val operationType = "payment"

					override fun invoke(operation: ExternalOperation): ExternalCallResult = error("Must look up crash ambiguity first")

					override fun lookup(operation: ExternalOperation): ExternalCallResult {
						assertFalse(TransactionSynchronizationManager.isActualTransactionActive())
						lookups.incrementAndGet()
						return ExternalCallResult.Succeeded("existing-payment")
					}
				}
			ExternalOperationWorker(
				store,
				mapOf("payment" to adapter),
				database,
				context.getBean(ArchitectProperties::class.java),
				context.getBean(MeterRegistry::class.java),
				context.getBean(JpaReconciliationCaseStore::class.java),
			).executeAvailable()
			assertEquals(1, lookups.get())
			assertEquals(ExternalStatus.SUCCEEDED, repository.findById(id).orElseThrow().status)
		}
	}

	@Test
	fun `maximum length operation name still produces a bounded review case`() {
		runner.run { context ->
			val store = context.getBean(JpaExternalOperationStore::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val id = store.schedule("p".repeat(300), "missing-adapter-long", byteArrayOf(1), UUID.randomUUID())
			ExternalOperationWorker(
				store,
				emptyMap(),
				database,
				context.getBean(ArchitectProperties::class.java),
				context.getBean(MeterRegistry::class.java),
				context.getBean(JpaReconciliationCaseStore::class.java),
			).executeAvailable()
			val review = context.getBean(ReconciliationCaseJpaRepository::class.java).findAll().single()
			assertEquals(300, review.reconcilerName.length)
			assertEquals(id.toString(), review.subjectKey)
			assertEquals(
				ExternalStatus.FAILED,
				context
					.getBean(ExternalOperationJpaRepository::class.java)
					.findById(id)
					.orElseThrow()
					.status,
			)
		}
	}

	@Test
	fun `exhausted safe retries create a durable manual review case`() {
		runner.run { context ->
			val store = context.getBean(JpaExternalOperationStore::class.java)
			val repository = context.getBean(ExternalOperationJpaRepository::class.java)
			val cases = context.getBean(ReconciliationCaseJpaRepository::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val id = store.schedule("payment", "exhausted-payment", byteArrayOf(1), UUID.randomUUID())
			val adapter =
				object : ReliableExternalOperationAdapter {
					override val operationType = "payment"

					override fun invoke(operation: ExternalOperation): ExternalCallResult {
						assertFalse(TransactionSynchronizationManager.isActualTransactionActive())
						return ExternalCallResult.Retryable("Remote service unavailable")
					}

					override fun lookup(operation: ExternalOperation): ExternalCallResult = error("Safe failure needs no lookup")
				}
			val properties = ArchitectProperties(externalOperations = ArchitectProperties.ExternalOperations(maxAttempts = 1))
			ExternalOperationWorker(
				store,
				mapOf("payment" to adapter),
				database,
				properties,
				context.getBean(MeterRegistry::class.java),
				context.getBean(JpaReconciliationCaseStore::class.java),
			).executeAvailable()
			assertEquals(ExternalStatus.MANUAL_REVIEW, repository.findById(id).orElseThrow().status)
			assertEquals(id.toString(), cases.findAll().single().subjectKey)
		}
	}

	@Test
	fun `saga emission rejects a changed correlation and rolls back the transition`() {
		runner.run { context ->
			val executor = context.getBean(JpaChoreographedSagaExecutor::class.java)
			val repository = context.getBean(SagaJpaRepository::class.java)
			val outbox = context.getBean(OutboxJpaRepository::class.java)
			val definition =
				choreographedSaga("invalid-emission", TestSagaState.STARTED) {
					on<FirstSagaEvent>(TestSagaState.STARTED, TestSagaState.MIDDLE) { _, action ->
						action.requestCompensation("compensation", event(UUID.randomUUID()))
					}
				}
			assertFailsWith<IllegalArgumentException> {
				executor.handle(definition, UUID.randomUUID(), FirstSagaEvent::class, event(), TestSagaState::valueOf)
			}
			assertEquals(0, repository.count())
			assertEquals(0, outbox.count())
		}
	}

	@Test
	fun `timeout moves saga to compensation state and blocks late success`() {
		runner.run { context ->
			val executor = context.getBean(JpaChoreographedSagaExecutor::class.java)
			val repository = context.getBean(SagaJpaRepository::class.java)
			val database = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))
			val sagaId = UUID.randomUUID()
			val correlationId = UUID.randomUUID()
			val definition =
				choreographedSaga("timeout-transition", TestSagaState.STARTED) {
					on<FirstSagaEvent>(TestSagaState.STARTED, TestSagaState.MIDDLE)
					on<SecondSagaEvent>(TestSagaState.MIDDLE, TestSagaState.COMPLETED)
					deadline(TestSagaState.MIDDLE, Duration.ofMinutes(1), TestSagaState.COMPENSATING) { action ->
						action.requestCompensation("compensation", event(action.correlationId))
					}
				}
			executor.handle(definition, sagaId, FirstSagaEvent::class, event(correlationId), TestSagaState::valueOf)
			database.executeWithoutResult {
				repository.findLocked(SagaId(definition.name, sagaId))!!.deadlineAt = Instant.now().minusSeconds(1)
			}
			val worker =
				SagaDeadlineWorker(
					repository,
					database,
					context.getBean(JpaOutboxStore::class.java),
					mapOf(definition.name to definition),
					context.getBean(MeterRegistry::class.java),
				)
			worker.fireDueDeadlines()
			worker.fireDueDeadlines()
			assertEquals("COMPENSATING", repository.findById(SagaId(definition.name, sagaId)).orElseThrow().state)
			assertEquals(1, context.getBean(OutboxJpaRepository::class.java).count())
			assertFalse(executor.handle(definition, sagaId, SecondSagaEvent::class, event(correlationId), TestSagaState::valueOf))
		}
	}

	private fun saga() =
		SagaEntity(
			id = SagaId("test", UUID.randomUUID()),
			correlationId = UUID.randomUUID(),
			state = "STARTED",
			createdAt = Instant.now(),
			updatedAt = Instant.now(),
		)

	private fun event(correlationId: UUID = UUID.randomUUID()) =
		EventEnvelope(
			eventType = "ticket.reserved",
			schemaVersion = 1,
			aggregateId = "ticket-1",
			aggregateVersion = 1,
			producer = "test",
			correlationId = correlationId,
			payload = byteArrayOf(1),
		)

	private enum class TestSagaState { STARTED, MIDDLE, COMPENSATING, COMPLETED }

	private class FirstSagaEvent

	private class SecondSagaEvent
}
