# Architecture decisions

## System overview

The framework coordinates state through local PostgreSQL transactions and durable asynchronous work. PostgreSQL is authoritative for each service; Kafka and external systems converge through idempotent processing, retries, compensation, and reconciliation.

```mermaid
flowchart LR
    Client[API client] -->|OAuth2 + mTLS| Service[Application service]
    Service -->|single JPA transaction| PostgreSQL[(PostgreSQL)]
    PostgreSQL --> Domain[Domain state]
    PostgreSQL --> Outbox[Outbox events]
    PostgreSQL --> Operations[External operation intents]
    PostgreSQL --> Saga[Saga participant state]

    Relay[Outbox relay] -->|claim leased rows| Outbox
    Relay -->|signed Avro events| Kafka[(Kafka)]
    Kafka --> Consumer[Reliable consumer]
    Consumer -->|inbox + business changes| PostgreSQL

    Worker[External operation worker] -->|claim leased intent| Operations
    Worker -->|idempotency key + mTLS/OAuth2| External[External system]
    External -->|result or status lookup| Worker
    Reconciler[Reconciler] --> PostgreSQL
    Reconciler --> External
```

## Source organization

Package boundaries follow capabilities so persistence, coordination, and worker behavior for one reliability concern can be reviewed together:

```text
architect-core/com/kenkwok/architect/core/
├── event/             # envelopes, publication, consumption, reliable transaction contracts
├── idempotency/       # request deduplication contracts and errors
├── external/          # durable external-operation contracts
├── saga/              # choreography DSL and transition contracts
└── reconciliation/    # drift detection and repair contracts

architect-spring-boot-starter/com/kenkwok/architect/starter/
├── configuration/     # properties and Spring Boot autoconfiguration
├── messaging/         # Avro envelope encoding and compatibility checks
├── security/          # event signing and sensitive-value protection
├── outbox/            # transactional publication persistence and relay
├── inbox/             # consumer deduplication and Kafka dispatch boundary
├── idempotency/       # JPA request-idempotency implementation
├── external/          # external-operation persistence and worker
├── saga/              # JPA saga state and deadline worker
├── reconciliation/    # durable cases and reconciliation runner
└── maintenance/       # retention cleanup
```

The starter explicitly lists entity and repository base classes in autoconfiguration because capability packages are siblings. The Spring imports resource points to the `configuration` package. Tests mirror these packages, while the ticketing example keeps its MVC/application packages (`controller`, `service`, `repository`, `domain`, `configuration`, and `saga`).

## Consistency model

For a plain-language explanation of these boundaries, see [Start here](getting-started.md). For implementation gaps and compatibility notes, see the [reliability review](reliability-review.md).

New inbox and outbox entities use explicit insert semantics rather than JPA merge. This lets primary-key constraints arbitrate concurrent receipts and prevents an event ID from replacing a committed event. Undecodable stored outbox rows are quarantined individually during claiming.

An external operation reclaimed from an expired in-progress lease starts with status lookup. Outcome and any required review case share a local transaction. Terminal rejection and retry exhaustion also create cases. Successful Kafka quarantine publication is required before recovery completes.

Saga deadline definitions can specify a destination state. Timeout commands, state changes, and any next deadline commit together. The original command-only overload remains available. Transition and deadline actions reject emitted events with a different correlation ID.

The framework uses local ACID transactions plus asynchronous convergence. XA/2PC is excluded because Kafka and arbitrary external HTTP APIs cannot provide a shared, dependable atomic transaction. Delivery is at least once and business effects are made idempotent.

The outbox relay claims rows through a pessimistic JPA write lock with the PostgreSQL skip-locked timeout hint and a lease. Before publishing each queued batch item, it locks the row and renews the lease; completion also locks and revalidates the status and token so a stale owner cannot overwrite a newer claim. It waits for Kafka acknowledgement before marking a row published. If a pod stops between those actions, the lease expires and another pod republishes the same event ID. Consumers atomically insert `(consumer_name, event_id)` before applying database changes, so that duplicate is harmless.

Aggregate IDs are Kafka keys, which preserves Kafka partition append order after publication. Claiming is concurrent across relay replicas, however, and does not serialize rows by aggregate. Consequently, the framework does not promise that database commit order becomes Kafka append order. Consumers use `aggregateVersion` to detect stale or out-of-order events; a system requiring strict publication order must add aggregate-aware serialization or constrain publishing concurrency and certify it under failure.

Runtime persistence is implemented with Spring Data JPA repositories and managed entities. Lock-aware JPQL repository methods use pessimistic write locks with the JPA skip-locked timeout hint. Flyway SQL remains the authoritative, reviewable database schema; Hibernate must validate rather than generate production schemas.

### Transactional outbox flow

```mermaid
sequenceDiagram
    autonumber
    participant API as Controller / listener
    participant TX as ReliableTransaction
    participant DB as PostgreSQL
    participant Relay as OutboxRelay
    participant Kafka

    API->>TX: execute business operation
    TX->>DB: persist aggregate with JPA
    TX->>DB: persist signed outbox event
    alt transaction succeeds
        DB-->>TX: commit both records
        TX-->>API: return result
    else transaction fails
        DB-->>TX: roll back both records
        TX-->>API: propagate failure
    end

    Relay->>DB: claim available rows with lock + lease
    DB-->>Relay: claimed event batch
    Relay->>Kafka: publish using aggregate ID as key
    Kafka-->>Relay: acknowledgement
    Relay->>DB: mark event PUBLISHED
    Note over Relay,DB: Crash after Kafka acknowledgement leaves the row leased.<br/>Lease expiry causes safe duplicate publication, never silent loss.
```

### Idempotent consumer flow

```mermaid
sequenceDiagram
    autonumber
    participant Kafka
    participant Dispatcher as ReliableKafkaDispatcher
    participant Inbox as Inbox repository
    participant Handler as Business handler
    participant DB as PostgreSQL

    Kafka->>Dispatcher: deliver signed Avro envelope
    Dispatcher->>Dispatcher: decode and verify signature
    Dispatcher->>Inbox: check consumer name + event ID
    alt first delivery
        Inbox->>DB: insert inbox record
        Dispatcher->>Handler: invoke inside same transaction
        Handler->>DB: persist business state and outbox events
        Inbox->>DB: set processed timestamp
        DB-->>Kafka: commit before offset progresses
    else duplicate delivery
        Inbox-->>Dispatcher: existing record
        Dispatcher-->>Kafka: acknowledge without invoking handler
    else handler fails
        DB-->>Dispatcher: roll back inbox and business changes
        Dispatcher-->>Kafka: retry, then quarantine after limit
    end
```

## External systems

External operations use the same principle: persist intent, invoke outside the transaction with a stable idempotency key, then persist the outcome. Reusing an operation type/key for different request bytes is rejected. Queued claims are renewed before invocation, and completion locks and validates ownership. Network ambiguity triggers status lookup. Unresolved ambiguity creates a durable reconciliation case rather than a blind retry.

```mermaid
stateDiagram-v2
    [*] --> PENDING: Persist operation intent
    PENDING --> IN_PROGRESS: Worker obtains lease
    RETRYABLE --> IN_PROGRESS: Retry after backoff
    IN_PROGRESS --> SUCCEEDED: Authoritative success
    IN_PROGRESS --> RETRYABLE: Known-safe retry
    IN_PROGRESS --> FAILED: Definitive rejection
    IN_PROGRESS --> STATUS_LOOKUP: Timeout / connection loss
    STATUS_LOOKUP --> SUCCEEDED: Remote state confirms success
    STATUS_LOOKUP --> RETRYABLE: Remote confirms no effect
    STATUS_LOOKUP --> MANUAL_REVIEW: Outcome remains ambiguous
    RETRYABLE --> MANUAL_REVIEW: Retry limit exhausted
    MANUAL_REVIEW --> [*]: Operator resolves with evidence
    SUCCEEDED --> [*]
    FAILED --> [*]
```

## Choreography

Each service owns its saga participant state. Typed definitions map an event class and current state to a transition and durable emitted events. Deadline actions run under a row lock and clear the deadline in the same transaction as their emitted compensation event. A separate projection may show global progress but is never authoritative.

Business teams own semantic compensation. The framework guarantees durable invocation, not that a compensation can reverse real-world effects.

```mermaid
flowchart TD
    Event[Verified domain event] --> Inbox{Already processed?}
    Inbox -->|Yes| Stop[No business effect]
    Inbox -->|No| State[Lock local saga state]
    State --> Transition{Valid transition?}
    Transition -->|No| Ignore[Leave state unchanged]
    Transition -->|Yes| Apply[Apply transition]
    Apply --> Emit[Persist commands/events in outbox]
    Apply --> Deadline[Set or clear durable deadline]
    Deadline --> Commit[Commit inbox, saga, and outbox together]
    Timer[Deadline worker] -->|expired state| Compensate[Persist compensation event]
    Compensate --> Commit
```

## Event contracts

The framework envelope is Avro and carries event, aggregate, causation, correlation, trace, producer, and signature metadata. The current codec embeds its envelope schema and emits raw Avro bytes; it does not implement Schema Registry wire framing. Application teams must define and register business-payload schemas, enforce backward compatibility in CI and the target registry, and configure registry authentication in their integration layer. Event IDs are immutable deduplication identities.

## Security boundaries

The starter provides HMAC verification and AES-256-GCM protection for persisted framework values; it does not configure application transport or API security. Deployments must authenticate workloads with mTLS, validate OAuth2 issuer, audience, expiry, and scopes, and give Kafka and Schema Registry distinct least-privilege principals. The ticketing example configures resource-server issuer validation and the `ticket.write` scope, but it does not add an audience validator.

HMAC signatures detect payload or metadata tampering after publication. Signature strings include a format version and key ID, and the MAC input uses length-prefixed fields so attacker-controlled delimiters cannot create ambiguous metadata. The current signer and data protector each accept one configured key ID, so rolling verification/decryption across old and new keys is not yet supported. Key material must remain recoverable for at least as long as signed messages can be replayed and protected rows are retained. Logs contain IDs and fingerprints, never raw secrets or sensitive payloads.

## Explicit non-guarantees

- No XA/2PC or end-to-end exactly-once delivery across PostgreSQL, Kafka, and external APIs.
- No global ordering, and no strict outbox commit-order guarantee with concurrent relay workers.
- No automatic correctness for non-database side effects inside a consumer handler.
- No built-in Schema Registry client, OpenTelemetry pipeline, OAuth audience validator, certificate lifecycle, or multi-key rotation key ring.
- No semantic guarantee that compensation reverses a real-world action; the application owns that decision.
