# Operations and failure runbook

Alert on outbox oldest-row age, quarantined outbox rows, Kafka consumer lag, duplicate rate changes, external operations in manual review, overdue sagas, and open reconciliation cases. Process readiness should fail only when a service cannot safely accept work; backlog alerts belong in monitoring rather than liveness checks. Thresholds must be derived from each application's SLO, configured retry/lease durations, and traffic profile rather than copied as universal constants.

## Framework metrics

The starter emits these Micrometer counters:

| Metric | Tags | Operational use |
| --- | --- | --- |
| `architect.outbox.published` | `destination` | Publication throughput |
| `architect.outbox.failed` | `destination` | Relay failure trend |
| `architect.inbox.processed` | `consumer` | Successful consumer effects |
| `architect.inbox.duplicate` | `consumer` | Replay/duplicate-rate changes |
| `architect.external.operation` | `type`, `result` | External call outcomes |
| `architect.saga.deadline` | `saga` | Deadline actions |
| `architect.reconciliation` | `name`, `action` | Repair/manual-review decisions |
| `architect.maintenance.deleted` | `table` | Retention cleanup volume |

These counters do not replace backlog gauges. Applications should add queries or platform exporters for oldest claimable outbox age, status counts, lease age, overdue saga count, reconciliation backlog, quarantine-topic depth, and consumer lag. The example exposes Actuator metrics; a Prometheus scrape endpoint additionally requires a Prometheus registry dependency in the deployed application.

## Required fault certification

Before adopting a framework release, run these scenarios with PostgreSQL, Kafka, Schema Registry, and a controllable HTTP stub:

1. Stop the process before and after the domain commit; verify no partial domain/outbox state.
2. Stop after Kafka acknowledgement and before the published marker; verify one duplicate delivery and one consumer business effect.
3. Stop a consumer before and after its transaction commit; verify replay convergence.
4. Hold a relay or external-operation lease past pod termination; verify another replica recovers it.
5. Return timeout after an external system committed; verify status lookup occurs before any retry.
6. Reject or time out compensation repeatedly; verify bounded retries, metrics, and manual escalation.
7. Deliver duplicate and out-of-order saga events; verify no invalid transition.
8. Tamper with signed event metadata and payload; verify rejection and quarantine.
9. Present expired tokens, incorrect OAuth audiences/scopes, invalid client certificates, and unauthorized Kafka principals; verify fail-closed behavior. Add an explicit audience validator before claiming this test passes—the example currently validates issuer and scope only.
10. Attempt an incompatible Avro schema change; verify CI and Schema Registry reject it.

## Recovery rules

- Never edit outbox payloads or event IDs. Replay the original row or event.
- Do not reset inbox records unless the corresponding business transaction is proven absent.
- Quarantined messages require ownership and a documented replay decision.
- Manual external-operation resolution must record the authoritative external reference and evidence.
- Do not blindly retry an ambiguous external operation or manually mark it successful without authoritative remote evidence.
- Retain inbox rows longer than the maximum Kafka replay window. Retain decryption keys while any cached idempotency response or external-operation request uses them.
- The current signer and data protector load one key each; dual-key rolling rotation is not supported. Rotate only during a coordinated drain/maintenance procedure, or first implement and certify a multi-key key ring. Back up old data-protection keys until all dependent rows have expired or been safely re-encrypted.

## Safe rollout and shutdown

- Apply additive Flyway migrations before code that requires them; never use Hibernate schema generation in production.
- Deploy consumers compatible with a new event version before producers emit it. Keep rollback consumers compatible with the old version during the rollout window.
- Stop accepting new commands, allow in-flight database transactions to finish, and then terminate workers. Leases make forced termination recoverable, but can delay takeover until expiry.
- Provision every `<source-topic>-quarantine` topic before enabling a listener. Because recovery preserves the source partition number, the quarantine topic must have at least as many partitions as the source.
- After a rollout, verify outbox age, failed counts, consumer lag, duplicate rate, expired leases, and reconciliation backlog before declaring success.
