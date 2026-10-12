# Configuration reference

This document records the configuration implemented by `ArchitectProperties` and the infrastructure required by the ticketing example. Spring Boot accepts the kebab-case property names shown below and standard duration values such as `250ms`, `30s`, `5m`, and `7d`.

## Starter properties

All properties use the `architect.reliability` prefix.

| Property suffix | Default | Purpose |
| --- | --- | --- |
| `service-name` | `unknown-service` | Producer/service identity written to framework metadata |
| `relay.enabled` | `true` | Enables the Kafka outbox relay when a `KafkaTemplate` exists |
| `relay.batch-size` | `100` | Maximum rows claimed per polling cycle |
| `relay.fixed-delay` | `250ms` | Delay between relay runs |
| `relay.lease-duration` | `30s` | Claim recovery window after a worker stops |
| `relay.publish-timeout` | `10s` | Maximum wait for Kafka acknowledgement |
| `relay.max-attempts` | `20` | Attempts before an outbox row is quarantined |
| `consumer.signature-required` | `true` | Fails startup unless an `EventSigner` is available and rejects unverifiable events |
| `consumer.retry-interval` | `1s` | Delay between listener retries |
| `consumer.max-retries` | `8` | Retry count before publishing to the quarantine topic |
| `idempotency.lease-duration` | `5m` | Time before an abandoned in-progress request can be taken over |
| `external-operations.enabled` | `true` | Enables durable external-operation polling |
| `external-operations.batch-size` | `25` | Maximum operation intents claimed per cycle |
| `external-operations.fixed-delay` | `1s` | Delay between operation-worker runs |
| `external-operations.lease-duration` | `30s` | Operation claim recovery window |
| `external-operations.max-attempts` | `12` | Attempts before manual review |
| `saga.deadlines-enabled` | `true` | Enables durable saga-deadline processing |
| `saga.deadline-delay` | `1s` | Delay between deadline scans |
| `reconciliation.enabled` | `true` | Enables registered reconcilers |
| `reconciliation.fixed-delay` | `1m` | Delay between reconciliation runs |
| `maintenance.enabled` | `true` | Enables retention cleanup |
| `maintenance.fixed-delay` | `1h` | Delay between cleanup runs |
| `maintenance.published-retention` | `7d` | Retention for published outbox rows |
| `maintenance.inbox-retention` | `30d` | Retention for processed inbox rows |
| `signing.enabled` | `true` | Creates the HMAC-SHA256 signer/verifier |
| `signing.key-id` | empty | Required nonblank identifier when signing is enabled |
| `signing.secret` | empty | Required secret of at least 32 characters when signing is enabled |
| `data-protection.enabled` | `true` | Creates AES-256-GCM protection for persisted sensitive values |
| `data-protection.key-id` | empty | Required nonblank identifier when protection is enabled |
| `data-protection.key-base64` | empty | Required Base64 encoding of exactly 32 key bytes |

Signature verification occurs whenever an `EventSigner` bean exists. When `consumer.signature-required` is `true`, startup fails if signing is disabled and no custom signer is provided. Tests that deliberately disable signing must also explicitly disable this requirement; production deployments should leave both enabled.

The relay lease must exceed one publish timeout; queued outbox and external-operation leases are renewed immediately before their side effect. External adapters must still configure their own invocation and lookup timeouts below the external-operation lease. Idempotency response retention must exceed the ownership lease. Choose retention from replay, audit, and data-recovery requirements; in particular, `maintenance.inbox-retention` must exceed the maximum Kafka replay window.

## Ticketing example environment

`ticketing-example/src/main/resources/application.properties` is secure by default. The example requires the following environment variables unless a local profile deliberately supplies equivalent properties:

| Variable | Required/default | Meaning |
| --- | --- | --- |
| `DATABASE_URL` | defaults to `jdbc:postgresql://localhost:5432/ticketing` | PostgreSQL JDBC URL |
| `DATABASE_USERNAME` | defaults to `ticketing` | Database user |
| `DATABASE_PASSWORD` | required | Database password |
| `KAFKA_BOOTSTRAP_SERVERS` | defaults to `localhost:9092` | Kafka bootstrap servers |
| `KAFKA_SECURITY_PROTOCOL` | defaults to `SSL` | Kafka security protocol |
| `KAFKA_KEYSTORE_LOCATION` | required | Client key store resource location |
| `KAFKA_KEYSTORE_PASSWORD` | required | Client key store password |
| `KAFKA_TRUSTSTORE_LOCATION` | required | Kafka trust store resource location |
| `KAFKA_TRUSTSTORE_PASSWORD` | required | Kafka trust store password |
| `OAUTH2_ISSUER_URI` | required | JWT issuer and discovery endpoint |
| `SERVER_SSL_ENABLED` | defaults to `true` | Enables HTTPS |
| `SERVER_KEYSTORE_LOCATION` | required | Server key store location |
| `SERVER_KEYSTORE_PASSWORD` | required | Server key store password |
| `SERVER_TRUSTSTORE_LOCATION` | required | Client-certificate trust store location |
| `SERVER_TRUSTSTORE_PASSWORD` | required | Client-certificate trust store password |
| `EVENT_SIGNING_KEY_ID` | required | Active HMAC key identifier |
| `EVENT_SIGNING_SECRET` | required, at least 32 characters | Active HMAC secret |
| `DATA_PROTECTION_KEY_ID` | required | Active AES key identifier |
| `DATA_PROTECTION_KEY_BASE64` | required, exactly 32 decoded bytes | Active AES-256 key |

Use Spring-compatible resource locations for key and trust stores, for example `file:/mounted-secrets/client.p12`. Do not put passwords or key material in checked-in profiles, shell history, logs, or command-line arguments.

The example also needs:

- PostgreSQL with permission to apply/read the Flyway schemas and operate the application tables.
- Kafka topics and least-privilege produce/consume ACLs, including pre-created `<source-topic>-quarantine` topics with at least the source partition count.
- An OAuth2 issuer whose access tokens include the `ticket.write` scope. Add an audience validator for the deployed API identifier.
- Server and Kafka certificates issued by trusted authorities, with a documented renewal process.
- A Schema Registry integration and compatibility policy for application-owned business payload schemas if the deployment uses a registry.

The test profile disables scheduled workers, signing, and data protection to keep context tests isolated. That profile is not suitable for a deployed environment.

## Autoconfiguration boundaries

The default Kafka recoverer requires successful quarantine publication before completing recovery. This adds no property: applications supplying their own `CommonErrorHandler` must preserve that behavior. External retry exhaustion, ambiguous outcomes, and definitive rejection create durable review cases; reclaimed in-progress operations use status lookup first.

Saga timeout state changes use the DSL overload `deadline(state, after, to)`, not a configuration property. The original overload retains its command-only behavior. See [review notes](reliability-review.md) for compatibility and rollout details.

The starter activates only when JPA's `EntityManagerFactory` and a `PlatformTransactionManager` are present. The relay and default Kafka error handler additionally require a `KafkaTemplate`. A fallback in-memory Micrometer registry is created only when the application has none. Applications may replace the default `EventEnvelopeCodec`, `EventSigner`, `SensitiveDataProtector`, or Kafka `CommonErrorHandler` with beans that meet their platform requirements.

The starter does not provide HTTP security, OAuth2 audience validation, TLS certificate management, Kafka/Schema Registry provisioning, Schema Registry wire framing, distributed tracing export, dashboards, or alert rules. These are application/platform responsibilities and must be included in production certification.

## Current cryptographic rotation constraint

Protected values and signatures contain a key ID, but the default implementations each load only one key. Changing a key immediately makes retained data or in-flight events created with the previous key unreadable or unverifiable. Until a multi-key key ring is implemented, use a coordinated drain/maintenance rotation and retain recoverable backups of data-protection keys for every protected row that may still be read.
