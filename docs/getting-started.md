# Start here: reliable work in plain language

Suppose a customer reserves a ticket. Your service saves the reservation, tells other services, and asks a payment provider to charge the customer. A process or network connection can fail between those steps. This framework saves enough information to resume the work and recognize repeats.

The main rule: **save business changes and the work they create together; perform network work afterward.** Each service commits its own database transaction. Other services catch up later. This is called eventual consistency. It is not one transaction across all systems.

## What the names mean

| Name | Plain meaning | Ticket example |
| --- | --- | --- |
| Idempotency | Repeating a request has the same committed result | Retry a reservation after losing the HTTP response |
| Outbox | A database list of messages waiting to be sent | Save the reservation and “ticket reserved” together |
| Relay | The worker that sends outbox messages | Send to Kafka, then record the acknowledgement |
| Inbox | A database record of messages already handled | Ignore a second delivery of the same payment event |
| External operation | A saved instruction to call another system | Save “authorize payment” before calling the API |
| Saga | A workflow made of several local steps | Reserve a seat, authorize payment, issue the ticket |
| Compensation | A business action that offsets an earlier action | Release a seat or refund a payment; not a database rollback |
| Reconciliation | Compare saved state with authoritative evidence and resolve differences | Ask whether a timed-out charge succeeded |
| Lease | Temporary ownership of work | Another worker takes over after a crash and lease expiry |
| Quarantine | A durable place for work needing investigation | Preserve an invalid event instead of discarding it |
| Aggregate | The business object whose changes belong together | One reservation; its ID is the Kafka partition key |
| Fingerprint | A deterministic digest of a request's meaning | Detect the same key used for a different seat |
| Correlation ID | An ID connecting one workflow's steps | Find the reservation, payment, and compensation together |

## Pick the parts your service needs

Start with idempotency for HTTP commands and an outbox for database changes that create events. Add the inbox when consuming events. Add external operations when calling a state-changing API. Add a saga when several business steps need explicit progress and compensation. Add reconciliation when saved state must be checked against another system.

`architect-core` defines small interfaces for business code. The starter supplies Spring/JPA implementations. `ticketing-example` shows application wiring; payment, issuance, and seat services must still be supplied separately.

## Follow one reservation

1. The client supplies an idempotency key. The application scopes it to the authenticated caller and operation, and fingerprints the validated request.
2. `IdempotencyExecutor` claims the request. A completed repeat returns the saved result. A different fingerprint is a conflict.
3. Inside `ReliableTransaction`, save the reservation and publish its event. Both records commit together. Inside the idempotency callback, saving the response joins that transaction too.
4. After commit, the relay sends to Kafka. A crash after Kafka accepts the event can cause another send with the same event ID.
5. The receiving service uses `ReliableKafkaDispatcher`. Its inbox receipt and business changes commit together, so repeated delivery does not repeat the database effect.
6. For payment, save an external-operation intent in the same transaction as the decision to charge. The worker calls the provider after commit.
7. A timeout is an unknown outcome. The worker looks up status. A recovered expired lease also starts with lookup. Unresolved ambiguity goes to manual review.

Do not call HTTP or Kafka from a transaction callback. A database rollback cannot undo a remote charge. Save the intent instead.

## Keep business decisions explicit

The framework supplies storage and execution boundaries. Your service defines authorization, key scope, event meaning, version checks, external adapters, and compensation policy.

- Use stable, distinct consumer names for distinct handlers. Changing a name changes the inbox deduplication scope.
- Decide how to handle version gaps: defer/retry, fetch authoritative state, or reconcile. Partitioning alone does not order concurrent database commits.
- Invoke sagas through the inbox. If `handle` returns `false`, no transition applied. Decide whether the event is safely irrelevant; otherwise throw so its receipt rolls back and retries eventually reach quarantine.
- A timeout beginning compensation should move to a compensation state. Use `deadline(state, duration, to) { ... }`. The original overload emits commands without changing state.
- Missing remote status is not proof that a charge failed when status lookup is eventually consistent. Return `Ambiguous` until another invocation is proven safe.
- Compensation can fail too. Define acknowledgement events, timeouts, and manual-review ownership for it.

Idempotency keys are global within the starter's table. Namespace them by trusted tenant/caller identity and operation using canonical encoding or a digest, within the 200-character limit. Never trust a request's `customerId` as authorization. The example demonstrates persistence mechanics and still needs your customer-ownership policy.

## Engineering principles behind the design

- **One responsibility per capability:** inbox code handles duplicate delivery; outbox code handles durable publication. Business policy stays in services and adapters.
- **Explicit dependencies:** inject interfaces and pass workflow IDs. Avoid hidden retries and implicit network effects.
- **Visible failures:** reject conflicting requests, preserve poison messages, and record work needing review.
- **Design for repetition:** remote effects need stable keys; consumers need durable receipts.
- **Short transactions:** locks protect database decisions and must not span network waits.
- **Test failure boundaries:** test rollback and replay alongside success. A happy-path test does not prove recovery.

Next: [adoption guide](adoption-guide.md) for integration, [configuration](configuration-reference.md) for settings, [operations](operations.md) for failure testing, and [review notes](reliability-review.md) for fixes and remaining limits.
