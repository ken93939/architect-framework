# Repository Guidelines

## Purpose and Non-Negotiable Guarantees

This repository provides a Kotlin/Spring Boot framework for reliable operations spanning PostgreSQL, Kafka, and external APIs. It implements local ACID transactions plus eventual convergence; never describe it as an XA transaction or an end-to-end exactly-once system.

Preserve these invariants in every change:

- Domain mutations and their outbox events commit in one database transaction.
- Kafka delivery is at least once; consumers obtain effectively-once business effects through atomic inbox deduplication.
- Event IDs are immutable. Aggregate IDs are Kafka partition keys. Kafka preserves broker append order within that partition, but concurrent relay instances do not by themselves guarantee outbox commit order; consumers must validate `aggregateVersion`.
- Network calls never execute while a database transaction is held open.
- State-changing external calls require a stable idempotency key and status lookup. Ambiguous results must be reconciled or sent to manual review before retrying.
- Saga transitions, emitted events, compensation requests, and deadlines are durable local transactions.
- Application teams define business compensation; the framework only guarantees its durable execution.

## Project Structure

This is a Gradle multi-module project using Kotlin 2.3, Spring Boot 4.1, and Java 21:

- `architect-core`: transport-neutral public contracts under `com.kenkwok.architect.core`, grouped into `event`, `idempotency`, `external`, `saga`, and `reconciliation`. Keep this module free of Spring, JPA, JDBC, and Kafka dependencies.
- `architect-spring-boot-starter`: Spring implementations under `com.kenkwok.architect.starter`, grouped by capability (`outbox`, `inbox`, `idempotency`, `external`, `saga`, and `reconciliation`) with cross-cutting `configuration`, `messaging`, `security`, and `maintenance` packages.
- `ticketing-example`: executable reference application under `com.kenkwok.architect.example`, organized into `controller`, `service`, `repository`, `domain`, `configuration`, and `saga` packages.
- `docs`: architecture, configuration, adoption, operations, and failure-certification guidance.

Tests mirror production packages under each module's `src/test/kotlin`. Flyway migrations live in the owning module's `src/main/resources/db/migration`. Never edit an already released migration; append a new version instead. Generated `build/` directories must not be committed.

## Build and Development Commands

Use the checked-in Gradle wrapper:

- `./gradlew test` runs all tests.
- `./gradlew clean build` performs the required full verification.
- `./gradlew :architect-core:test` runs contract/DSL tests.
- `./gradlew :architect-spring-boot-starter:test` runs starter and persistence-boundary tests.
- `./gradlew :ticketing-example:bootRun` starts the example after its required environment and infrastructure are configured.
- `./gradlew ktlintCheck` checks Kotlin formatting across every module.
- `./gradlew ktlintFormat` applies ktlint formatting changes.

On Windows, use `gradlew.bat`. A production certification also requires the PostgreSQL/Kafka/Schema Registry fault scenarios in `docs/operations.md`; a green unit build alone is insufficient for a release.

## Coding and API Conventions

Follow standard Kotlin naming and the repository's tab indentation. Prefer immutable values, explicit interfaces, constructor injection, strict null safety, and small typed APIs. Avoid reflection-heavy annotations, hidden thread-local state, and magic retries. Framework defaults should be safe, observable, bounded, and overridable through explicit extension points.

Run `./gradlew ktlintCheck` before submitting a change. The root `.editorconfig` is the authoritative formatting configuration; do not bypass ktlint or hand-maintain conflicting IDE formatting settings.

Keep one primary top-level class or interface per Kotlin file and name the file after it. Small private helpers and tightly local data classes, composite IDs, or status enums may remain with their owning type. In the example application, keep HTTP concerns in `controller`, orchestration in `service`, persistence access in `repository`, entities/API models in `domain`, Spring beans in `configuration`, and event workflow handling in `saga`.

Organize framework code by business capability before technical layer. A capability's entity, repository, store, and worker stay together so its consistency boundary is visible. Put only truly shared transport encoding in `messaging`, cryptography in `security`, and bean wiring/properties in `configuration`. Package declarations must match directories, and tests must mirror the package of the subject under test. When moving an entity or repository, update `@EntityScan`, `@EnableJpaRepositories`, and the Spring autoconfiguration imports resource; compilation alone does not prove runtime discovery.

Keep `architect-core` backward compatible. Treat changes to event envelopes, saga DSL types, external-operation contracts, public exceptions, and database schema as public API changes. Document compatibility impact and add migration guidance.

Use UTC `Instant`, UUID event/correlation IDs, bounded error text, and length-prefixed or canonical-serialization request fingerprints. Never concatenate untrusted fields with a delimiter for signatures or fingerprints. Do not introduce global event ordering assumptions. Database workers must use leases or row locks that recover safely after a pod crash. A stale owner must lock and revalidate its lease token and status before updating a row, and batch workers must renew queued leases before side effects.

Runtime persistence uses Spring Data JPA entities and repositories. Do not introduce `JdbcTemplate`, native SQL, or direct connection handling into application/runtime code. JPQL is acceptable for lock-aware repository queries that cannot be expressed safely as derived methods. Keep PostgreSQL DDL in Flyway, keep Hibernate schema generation disabled outside tests, and ensure entity mappings remain compatible with the migrations.

## Testing Requirements

Name test classes with the `Tests` suffix and use descriptive backtick test names. Every reliability change needs tests for both the success path and its critical failure boundary.

At minimum, cover relevant cases from this list:

- Transaction rollback between domain mutation and outbox creation.
- Crash ambiguity before/after Kafka acknowledgement or external response.
- Duplicate, concurrent, and out-of-order delivery.
- Lease expiry and takeover by another worker.
- Idempotency-key payload mismatch.
- Saga timeout and compensation failure.
- Signature tampering, encryption purpose mismatch, incompatible Avro schemas, and unauthorized access.

Use fast unit/H2 tests for isolated behavior and Testcontainers with real PostgreSQL/Kafka for SQL dialect, locking, and integration semantics. Never weaken production SQL merely to satisfy H2.

## Security and Data Handling

Security controls are fail-closed by default. Event signing and AES-256-GCM protection require externally supplied keys. The starter secures persisted messages but does not configure application or platform transport security. Production applications must configure HTTP and Kafka mTLS, short-lived OAuth2 tokens, explicit issuer and audience validation, and scopes. The example configures issuer validation and the `ticket.write` scope; audience validation remains an application responsibility. Use separate least-privilege identities for database, Kafka, Schema Registry, and external systems.

The current signing and data-protection implementations each load one active key. A key ID in the encoded value supports diagnosis but is not a multi-key key ring. Do not document zero-downtime key rotation as supported until verification can accept old and new keys concurrently. Never remove a data-protection key while retained rows still require it.

Never commit secrets, certificates, tokens, raw production payloads, or machine-specific settings. Never log sensitive request/response bodies. Business events must not contain credentials, payment data, or unrestricted PII. New persisted sensitive fields must use `SensitiveDataProtector` with a purpose string that prevents ciphertext swapping.

Do not silently skip invalid signatures, deserialization failures, poison messages, exhausted retries, or irreconcilable external state. Quarantine or create a durable reconciliation case with enough nonsensitive metadata for an operator.

When `consumer.signature-required` is true, startup must fail unless an `EventSigner` exists. External-operation idempotency must compare the original request bytes before returning an existing operation ID. Saga events must retain the saga's correlation ID. Preserve these checks in custom implementations and tests.

## Documentation and Pull Requests

Treat documentation claims as part of the public contract. Update `README.md`, `docs/configuration-reference.md`, `docs/adoption-guide.md`, architecture decisions, operations guidance, and `CHANGELOG.md` when public behavior, defaults, metrics, configuration, or operational requirements change. Keep property names and defaults synchronized with `ArchitectProperties`, and distinguish starter behavior from example and platform configuration. Pull requests must state the consistency/security impact, database and event-schema changes, backward compatibility, verification performed, and any required rollout order.

Use focused imperative commits such as `Add external operation lease recovery` or Conventional Commit prefixes. Do not combine framework API changes, migrations, and unrelated cleanup without a clear reason.
