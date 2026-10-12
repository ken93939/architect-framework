# Application adoption guide

This guide is the minimum path for a Spring Boot service to adopt Architect Framework safely.

For terminology and a ticket journey, read [Start here](getting-started.md). The framework owns durable execution; your application owns authorization, event meaning, and business recovery policy.

## 1. Add the starter and infrastructure

Depend on `architect-spring-boot-starter`. Provide PostgreSQL, Kafka, Schema Registry integration for business schemas, OAuth2 workload identity, mTLS certificates, a signing secret, and a separate Base64-encoded 32-byte data-protection key. Apply the starter's Flyway migration before accepting traffic. Use `docs/configuration-reference.md` as the property and prerequisite checklist.

Application aggregates should use Spring Data JPA repositories. The starter automatically registers its own entities and repositories; the application remains responsible for scanning its domain entity/repository packages. Do not bypass `ReliableTransaction` with direct SQL or publish business events directly from JPA callbacks.

Production must keep signing and data protection enabled. Local tests may disable scheduled workers and cryptography explicitly, as demonstrated in `ticketing-example/src/test/resources/application.properties`.

## 2. Make API commands idempotent

Require an `Idempotency-Key` on every state-changing request. Calculate a deterministic, domain-separated fingerprint from a canonical serialization or length-prefixed fields and call `IdempotencyExecutor.execute`; delimiter concatenation is unsafe for untrusted values. Reusing a key with another payload is a conflict; concurrent execution returns an in-progress error; a completed duplicate returns the protected cached response. Response retention must exceed the configured ownership lease.

Keep the domain mutation inside `ReliableTransaction` and publish its event from the same block:

```kotlin
idempotency.execute(key, fingerprint, retention) {
	reliableTransaction.execute {
		repository.save(aggregate)
		publish(topic, envelope)
	}
	IdempotentResult(201, "application/json", response)
}
```

Do not publish directly through `KafkaTemplate` for business state changes.

## 3. Consume through the inbox boundary

The inbox is a receipt, not a workflow engine: it prevents repeated delivery from repeating a committed database effect. The handler must still decide whether the event is valid for the current business state.

Kafka listener values must pass through `ReliableKafkaDispatcher`. Give every logical handler a stable consumer name. Inbox insertion, handler changes, and new outbox events then share one transaction.

```kotlin
@KafkaListener(topics = ["payment.events.v1"], groupId = "ticket-payment-handler")
fun receive(value: ByteArray) {
	dispatcher.dispatch("ticket-payment-handler", value) { event ->
		service.applyPayment(event)
	}
}
```

Throw on invalid event types or payloads. The configured error handler retries a bounded number of times and publishes exhausted records to `<source-topic>-quarantine`.

Recovery requires a successful quarantine send. If that send fails, the source record remains eligible for retry. Pre-create quarantine topics and test their write permissions.

## 4. Define event contracts

Use Avro for business payloads and register schemas under a subject owned by the producing team. Run `AvroContractCompatibility.requireBackwardCompatible` in contract tests and enforce backward compatibility in Schema Registry. Never reuse an event type for a different meaning.

Populate the framework envelope with an immutable event ID, aggregate ID/version, producer, correlation and causation IDs, and trace context. Consumers must tolerate duplicates and reject, defer, or reconcile invalid aggregate-version transitions. Aggregate partitioning does not guarantee outbox database-commit order when relay workers run concurrently.

## 5. Call external systems durably

Think of an external operation as a saved to-do item. Schedule it inside the transaction that decides to perform the side effect, so a rollback removes both the decision and the to-do item.

Persist an operation through `ExternalOperationScheduler`; do not call the external system from a controller or database transaction. Reusing an operation type/idempotency key with different request bytes is rejected. Implement `ReliableExternalOperationAdapter.invoke` and `lookup` using the same idempotency key, and set both network timeouts below the operation lease. Return:

- `Succeeded` only with an authoritative external reference.
- `Retryable` only when another invocation is known to be safe.
- `Ambiguous` when the remote outcome is unknown; the worker performs status lookup.
- `Rejected` for a definitive business or contract failure.

If the external API cannot support idempotency and status lookup, define an explicit manual-resolution path rather than automatic retries.

Recovered in-progress operations use lookup before another invocation. Lookup may return `Retryable` only when another call with the same key is proven safe. Ambiguous results, exhausted retries, and definitive rejections create review cases in the same transaction as the outcome. Adapter reason text must not contain sensitive bodies or credentials.

## 6. Model long workflows as local saga participants

Define a `ChoreographedSagaDefinition` bean with explicit states, event-driven transitions, bounded deadlines, and idempotent compensations. Each participating service owns only its local saga state. Avoid event cycles and do not treat a monitoring projection as authoritative workflow state.

Use `ticketing-example/src/main/kotlin/com/kenkwok/architect/example/configuration/TicketPurchaseSagaConfiguration.kt` as the reference for payment rejection and timeout compensation.

Use `deadline(waitingState, duration, compensationState) { ... }` to move into compensation atomically with timeout commands. The original overload leaves state unchanged. Emitted events must keep `context.correlationId`. Handle the executor's `false` result explicitly: if an event needs deferral or investigation, throw inside the inbox handler rather than silently completing its receipt. Define compensation acknowledgement and escalation policy too.

## 7. Operate and certify

Create alerts for oldest outbox age, quarantine depth, consumer lag, overdue sagas, external operations in manual review, and open reconciliation cases. Retain inbox entries longer than the maximum Kafka replay window.

Before production rollout:

- Complete every applicable fault scenario in `docs/operations.md` using real PostgreSQL and Kafka.
- Verify topic ACLs, OAuth scopes/audiences, certificate rotation, Schema Registry compatibility, signing-key rotation, and data-protection key recovery.
- Confirm dashboards and runbooks identify the owning application and correlation ID without exposing payload data.
- Roll out consumers that understand new event versions before producers emit them.
- Verify that inbox retention exceeds the maximum Kafka replay window and that old signing/data-protection keys remain available for all retained data. The current implementation supports only one active key, so a zero-downtime key rotation requires a framework key-ring enhancement before rollout.
