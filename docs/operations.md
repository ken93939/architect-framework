# Operations and failure runbook

Alert on outbox oldest-row age, quarantined outbox rows, Kafka consumer lag, duplicate rate changes, external operations in manual review, overdue sagas, and open reconciliation cases. Process readiness should fail only when a service cannot safely accept work; backlog alerts belong in monitoring rather than liveness checks.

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
9. Present expired tokens, incorrect OAuth audiences/scopes, invalid client certificates, and unauthorized Kafka principals; verify fail-closed behavior.
10. Attempt an incompatible Avro schema change; verify CI and Schema Registry reject it.

## Recovery rules

- Never edit outbox payloads or event IDs. Replay the original row or event.
- Do not reset inbox records unless the corresponding business transaction is proven absent.
- Quarantined messages require ownership and a documented replay decision.
- Manual external-operation resolution must record the authoritative external reference and evidence.
- Rotate signing keys by deploying consumers that trust both key IDs, switching producers, draining old events, then removing the old key.
