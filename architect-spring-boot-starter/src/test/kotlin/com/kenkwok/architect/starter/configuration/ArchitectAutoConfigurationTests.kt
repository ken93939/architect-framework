package com.kenkwok.architect.starter.configuration

import com.kenkwok.architect.core.event.EventEnvelope
import com.kenkwok.architect.core.event.ReliableTransaction
import com.kenkwok.architect.core.idempotency.IdempotencyConflictException
import com.kenkwok.architect.core.idempotency.IdempotencyExecutor
import com.kenkwok.architect.core.idempotency.IdempotentResult
import com.kenkwok.architect.starter.idempotency.JpaIdempotencyExecutor
import com.kenkwok.architect.starter.inbox.ReliableKafkaDispatcher
import com.kenkwok.architect.starter.messaging.EventEnvelopeCodec
import com.kenkwok.architect.starter.outbox.JpaOutboxStore
import com.kenkwok.architect.starter.outbox.OutboxJpaRepository
import com.kenkwok.architect.starter.saga.SagaEntity
import com.kenkwok.architect.starter.saga.SagaId
import com.kenkwok.architect.starter.saga.SagaJpaRepository
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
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
			).withUserConfiguration(Infrastructure::class.java)
			.withPropertyValues(
				"spring.datasource.url=jdbc:h2:mem:autoconfig;DB_CLOSE_DELAY=-1",
				"spring.jpa.hibernate.ddl-auto=create-drop",
				"architect.reliability.signing.enabled=false",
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

	private fun saga() =
		SagaEntity(
			id = SagaId("test", UUID.randomUUID()),
			correlationId = UUID.randomUUID(),
			state = "STARTED",
			createdAt = Instant.now(),
			updatedAt = Instant.now(),
		)

	private fun event() =
		EventEnvelope(
			eventType = "ticket.reserved",
			schemaVersion = 1,
			aggregateId = "ticket-1",
			aggregateVersion = 1,
			producer = "test",
			correlationId = UUID.randomUUID(),
			payload = byteArrayOf(1),
		)

	@Configuration(proxyBeanMethods = false)
	class Infrastructure {
		@Bean fun meterRegistry(): MeterRegistry = SimpleMeterRegistry()
	}
}
