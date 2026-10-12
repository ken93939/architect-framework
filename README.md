# Architect Framework

Architect Framework is a Kotlin/Spring Boot foundation for business operations that update PostgreSQL, publish Kafka events, and call external systems. It provides durable eventual consistency; it does **not** claim that unrelated systems participate in one distributed transaction.

In everyday terms: save a business change and its next steps together, then let workers deliver those steps. Saved IDs and receipts let processing resume safely after crashes or repeated requests.

New to these patterns? Start with the [plain-language guide](docs/getting-started.md). The [reliability review](docs/reliability-review.md) explains corrected gaps, compatibility, and remaining limits.

## Guarantees

For framework-compliant handlers:

- Domain changes and outbox records commit atomically.
- Kafka publication is at least once. A producer crash can cause a duplicate but cannot silently lose a committed event.
- Inbox insertion and database-backed consumer side effects commit atomically, producing one committed business effect per consumer/event ID. External calls must first be represented as durable operation intents.
- API and external-operation idempotency keys cannot be reused with a different request.
- Required event signatures fail closed when no verifier is configured, and signatures use versioned, length-prefixed canonical metadata.
- External calls are executed from durable intents, queried after ambiguous outcomes, and escalated when they cannot be resolved safely.
- Saga state, emitted events, compensations, and deadlines are durable local transactions.

Aggregate ID is used as the Kafka key, so Kafka preserves broker append order for an aggregate's partition. Multiple relay instances can claim committed outbox rows concurrently, however, so strict database-commit ordering is not a framework guarantee. Consumers must use `aggregateVersion` to reject, defer, or reconcile stale and out-of-order events. Global ordering is unsupported.

## Modules

- `architect-core`: transport-neutral contracts grouped into `event`, `idempotency`, `external`, `saga`, and `reconciliation` packages.
- `architect-spring-boot-starter`: capability packages for `outbox`, `inbox`, `idempotency`, `external`, `saga`, and `reconciliation`, supported by focused `configuration`, `messaging`, `security`, and `maintenance` packages.
- `ticketing-example`: OAuth2/mTLS-oriented reference application showing atomic ticket reservation, idempotent HTTP ingress, event creation, and a choreographed purchase saga.

Applications use `ReliableTransaction` for domain state plus events:

```kotlin
reliableTransaction.execute {
	repository.save(aggregate)
	publish("ticket.events.v1", envelope)
}
```

Kafka listeners pass the raw value through `ReliableKafkaDispatcher`; the supplied handler and inbox insertion run in the same database transaction:

```kotlin
dispatcher.dispatch("payment-ticket-handler", record.value()) { event ->
	service.applyPayment(event)
}
```

External adapters must implement `invoke` and `lookup` with the same idempotency key. A state-changing API without idempotency and status lookup is not safe for automatic retries and must use manual resolution.

## Production configuration

Apply the bundled Flyway migrations and configure PostgreSQL, Kafka, OAuth2, workload mTLS, event signing, and data protection. Signing is enabled by default and startup fails unless `architect.reliability.signing.key-id` and a secret of at least 32 characters are supplied. AES-256-GCM protection for cached API responses and external-operation requests is also enabled by default and requires a Base64-encoded 32-byte key. Secrets must come from workload identity or a secrets manager, never source control. The starter does not configure HTTP/Kafka mTLS or OAuth validation for an application; those are explicit application and platform responsibilities.

Runtime database access uses Spring Data JPA. Flyway remains authoritative for schema creation; configure Hibernate with schema validation in production rather than `create` or `update`.

Kafka principals require only produce permission for owned topics and consume permission for assigned groups/topics. Enforce backward Avro compatibility in Schema Registry and CI. Do not place credentials, authentication tokens, payment data, or unrestricted PII in events.

The example is intentionally fail-closed and does not start from a bare checkout: PostgreSQL, Kafka, an OAuth issuer, TLS stores, and cryptographic keys must be supplied. See `docs/configuration-reference.md` for every framework property, default, and required example environment variable.

## Verification

```shell
./gradlew test
./gradlew clean build
./gradlew ktlintCheck
```

Tests cover transaction and inbox rollback, duplicate consumption, idempotency recovery/conflicts, stale lease ownership, outbox availability, signature tampering/canonicalization, external-operation request conflicts, saga correlation/deadline validation, Avro compatibility, and autoconfiguration. Production certification should additionally run the fault scenarios in `docs/operations.md` against real PostgreSQL and Kafka containers.

## Further documentation

- `docs/architecture.md`: consistency, choreography, contracts, and security decisions.
- `docs/configuration-reference.md`: starter properties, example environment variables, infrastructure prerequisites, and current limitations.
- `docs/adoption-guide.md`: application-team integration checklist and usage patterns.
- `docs/operations.md`: monitoring, failure certification, recovery, and key rotation.
- `CHANGELOG.md`: delivered capabilities and remaining production-certification work.
