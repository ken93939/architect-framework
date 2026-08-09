# Architecture decisions

## Consistency model

The framework uses local ACID transactions plus asynchronous convergence. XA/2PC is excluded because Kafka and arbitrary external HTTP APIs cannot provide a shared, dependable atomic transaction. Delivery is at least once and business effects are made idempotent.

The outbox relay claims rows with PostgreSQL `FOR UPDATE SKIP LOCKED` and a lease. It waits for Kafka acknowledgement before marking a row published. If a pod stops between those actions, the lease expires and another pod republishes the same event ID. Consumers atomically insert `(consumer_name, event_id)` before applying business changes, so that duplicate is harmless.

Runtime persistence is implemented with Spring Data JPA repositories and managed entities. Lock-aware JPQL repository methods use pessimistic write locks with the JPA skip-locked timeout hint. Flyway SQL remains the authoritative, reviewable database schema; Hibernate must validate rather than generate production schemas.

External operations use the same principle: persist intent, invoke outside the transaction with a stable idempotency key, then persist the outcome. Network ambiguity triggers status lookup. Unresolved ambiguity creates a durable reconciliation case rather than a blind retry.

## Choreography

Each service owns its saga participant state. Typed definitions map an event class and current state to a transition and durable emitted events. Deadline actions run under a row lock and clear the deadline in the same transaction as their emitted compensation event. A separate projection may show global progress but is never authoritative.

Business teams own semantic compensation. The framework guarantees durable invocation, not that a compensation can reverse real-world effects.

## Event contracts

The framework envelope is Avro and carries event, aggregate, causation, correlation, trace, producer, and signature metadata. Business payloads must also be Avro and registered under an owning team's subject. Compatibility is backward by default. Aggregate IDs are Kafka keys; event IDs are immutable deduplication identities.

## Security boundaries

Use mTLS to authenticate workloads at transport level and OAuth2 scopes for API authorization. Kafka and Schema Registry use distinct least-privilege workload principals. HMAC signatures detect payload or metadata tampering after publication; key IDs support rotation. Logs contain IDs and fingerprints, never raw secrets or sensitive payloads.
