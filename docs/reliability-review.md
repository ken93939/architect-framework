# Reliability review

This review covers local transactions, messaging, external calls, sagas, and operator recovery. It does not certify a deployment as production ready. Existing uncommitted improvements were preserved.

## Gaps corrected

| Gap | Consequence | Correction |
| --- | --- | --- |
| JPA treated assigned-ID inbox/outbox records as updates | A new receipt could merge after a race; an event ID could replace an existing event | New entities use insert semantics; primary-key conflicts roll back |
| External lease recovery invoked before checking status | A crashed call could repeat before resolving its outcome | Recovered in-progress operations start with lookup |
| Outcome and review case committed separately | A crash could leave manual-review state without a case | Outcome and required case commit together; stale workers create neither |
| Retry exhaustion and rejection lacked cases | Operators could miss terminal work | Those outcomes also create durable review cases |
| Quarantine send success was not explicitly required | Failed recovery publication could acknowledge a poison record | Recovery fails when quarantine publication fails |
| Saga actions could emit a different correlation ID | Commands could lose their workflow link | Transition and deadline contexts reject mismatched IDs |
| Timeout retained the success-path state | Late success could resume a compensating workflow | An additive deadline overload changes state atomically; the example uses it |
| Example ignored missing transitions | An event could be acknowledged without applying its step | Throw to retain retry/quarantine handling |
| A damaged stored envelope rolled back the claim batch | Healthy events stalled behind a poison row | Quarantine that row while healthy rows remain claimable |
| Review-name prefix exceeded the column limit for valid long operation names | Terminal outcome and case could repeatedly roll back | Bound the review label to 300 characters and align external/review entity lengths with Flyway |

## Compatibility and rollout

No database migration, event-schema change, or property-default change is required. The original deadline overload preserves its behavior. Adopt the overload with `to` where timeout changes the business path. Review sagas already timed out under the old behavior using authoritative evidence; changing a definition does not repair existing state.

New inbox/outbox entity instances insert even with assigned IDs. To update administrative metadata, load the existing entity inside a transaction. Never construct a replacement to edit an immutable event. These entities now implement Spring Data `Persistable`.

`ClaimedExternalOperation` adds a defaulted recovery flag, and the starter's `finish` now returns whether the owner recorded the result. These JVM signatures change: recompile consumers directly using these implementation types against this pre-release starter. Existing core saga DSL calls remain source compatible; recompile consumers during upgrade. Prefer core interfaces for business code.

Provision quarantine topics and verify write permissions before rollout. A quarantine outage now keeps the source record retryable. Ensure lookup returns `Retryable` only when another invocation is safe; eventually consistent missing status is `Ambiguous`. Keep adapter reason text nonsensitive and invocation/lookup timeouts below the lease.

## Remaining limits and responsibilities

- PostgreSQL skip-locked behavior, concurrent claims, Kafka acknowledgements, and quarantine outages need real-infrastructure certification. H2 transactional tests do not prove PostgreSQL locking semantics.
- Deduplication lasts only while receipts are retained. Older replays can repeat work. Permanent business uniqueness needs application constraints or a business ledger.
- Concurrent relays do not guarantee database commit order. Applications validate aggregate versions and resolve gaps.
- A lease cannot stop a slow remote request. Provider idempotency remains mandatory even though stale database completions are rejected.
- Saga execution needs the inbox for deduplication. Saga creation and external scheduling can encounter unique-key races; retry the whole rolled-back transaction, never continue after a constraint error.
- Deadline callbacks share a database transaction for a batch. A failing callback rolls back the batch. Keep callbacks deterministic, emit durable commands only, and alert on overdue sagas and missing definitions.
- Review cases can duplicate under concurrent creation. They are a work list, not a lock. Reconcilers run on each replica; repairs must be idempotent or use application ownership.
- The adapter's `compensate` method is an extension point, not an automatically invoked worker step. Model compensation as durable intents or commands with business-specific escalation.
- Signing/encryption accept one key each. Transport security, OAuth audiences, request ownership, Schema Registry integration, and alerts remain deployment/application responsibilities.
- External request protection currently joins operation type and key with colons for its purpose. Use application-controlled operation names without colons to prevent distinct pairs sharing a purpose. Changing the encoding needs retained-ciphertext compatibility handling.
- Start HTTP idempotency outside an existing database transaction. Its claim/cleanup transactions use `REQUIRES_NEW`; an outer transaction already holding those rows can block them.

Regression coverage includes commit/rollback, duplicate insert rejection, lookup-first recovery, outcome/case rollback, retry exhaustion, correlation rejection, timeout-state changes, and poison-row isolation. See [operations](operations.md) for PostgreSQL/Kafka certification scenarios.
