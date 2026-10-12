# Changelog

All notable changes to this project are documented here. The project currently uses pre-release version `0.1.0-SNAPSHOT`.

## Unreleased

### Changed

- Require insert semantics for new inbox/outbox entities, isolate undecodable stored outbox records, and require successful Kafka quarantine publication before completing recovery.
- Look up reclaimed external operations before invocation and commit outcome/review cases together, including retry exhaustion and definitive rejection.
- Bound external review labels and align external-operation/review entity field lengths with the existing Flyway schema.
- Enforce correlation IDs on saga emissions and add a source-compatible deadline overload with a destination state. The ticketing example moves into compensation on timeout and rejects unapplied transitions.
- Add a plain-language learning guide and a reliability review with explicit application responsibilities, compatibility notes, and production-certification limits. No schema migration, event format, or property-default changes; recompile consumers of changed starter implementation types.

- Hardened reliability invariants after an implementation audit: signature requirements now fail closed, HMAC input is versioned and length-prefixed, queued worker leases are renewed, stale completions lock and revalidate ownership, external-operation keys reject payload changes, idempotency retention must exceed its lease, and saga correlation IDs cannot change mid-workflow.
- Added fail-fast bounds for worker configuration and persisted metadata, overridable cryptography beans, a fallback Micrometer registry, isolated batch failures, explicit idempotency HTTP errors, and collision-safe ticket request fingerprints.
- Reorganized `architect-core` public contracts into capability packages and the Spring starter into capability-focused implementation packages, with mirrored tests and explicit multi-package JPA scanning. This is a pre-release source-compatibility change: imports from the former flat `com.kenkwok.architect.core` and `com.kenkwok.architect.starter` packages must be updated.
- Audited documentation against the implementation, clarified concurrent-relay ordering, transport-security ownership, Schema Registry boundaries, and current single-key rotation limitations.
- Added a complete starter and ticketing-example configuration reference plus concrete metrics, rollout, retention, and quarantine-topic guidance.
- Replaced runtime `JdbcTemplate` SQL with Spring Data JPA entities and repositories across outbox, inbox, idempotency, saga, external-operation, reconciliation, maintenance, and ticketing persistence.
- Added pessimistic JPA worker claiming with skip-locked hints, optimistic saga/domain versions, and lease-based idempotency ownership.
- Kept Flyway SQL as the authoritative production schema and JPA tests on Hibernate-generated H2 schemas.
- Split multi-type source files and reorganized the ticketing example into conventional MVC/domain/configuration/saga packages.
- Added Mermaid architecture flows for topology, outbox delivery, inbox deduplication, external-operation recovery, and saga compensation, plus reliability-focused KDoc on critical classes.

### Added

- Added Gradle ktlint enforcement for every Kotlin module and a root `.editorconfig`.
- Split the repository into `architect-core`, `architect-spring-boot-starter`, and `ticketing-example` modules.
- Added transactional PostgreSQL outbox/inbox persistence and a lease-based Kafka polling relay.
- Added idempotent API execution with request-fingerprint conflict detection and protected cached responses.
- Added durable external-operation intents, crash-recoverable leases, status lookup after ambiguous responses, bounded retries, and manual reconciliation cases.
- Added a typed choreographed-saga DSL, durable participant state, compensation events, and deadline processing.
- Added Avro event envelopes, backward-compatibility validation, per-aggregate partitioning, HMAC-SHA256 signatures, and Kafka quarantine handling.
- Added AES-256-GCM protection for sensitive persisted framework values with key IDs and purpose-bound authenticated encryption.
- Added Spring Boot autoconfiguration, Flyway migrations, Micrometer metrics, retention maintenance, and reconciliation extension points.
- Added an OAuth2/mTLS ticketing example demonstrating reservation, payment, issuance, timeout, and compensation flows.
- Added architecture, adoption, operations, and contributor guidance.

### Verification

- Added regression tests for inbox rollback, unsigned startup, future event timestamps, stale leases, idempotency failure recovery/retention, external request conflicts, saga correlation, canonical-signature collisions, configuration bounds, and request-fingerprint boundaries.
- Added tests for transaction commit/rollback atomicity, Avro round trips and compatibility, signature tampering, data-protection purpose isolation, saga validation, and starter autoconfiguration.
- Verified with `./gradlew clean build` on Java 21.

### Known production-certification work

- Execute the documented fault-injection suite against real PostgreSQL, Kafka, Schema Registry, and controlled external HTTP services.
- Bind Schema Registry authentication and compatibility policy to the target platform's managed registry.
- Add multi-key verification/decryption for zero-downtime cryptographic key rotation.
- Add explicit OAuth2 audience validation to the ticketing example and certify it with invalid-audience tests.
- Certify or implement aggregate-aware relay serialization if an application requires database-commit order per aggregate.
