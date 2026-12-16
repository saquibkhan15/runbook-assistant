# RB-005 Duplicate payment events and idempotency

Owner: Payments Platform team.

## Why duplicates happen
Kestrel's messaging is at-least-once. Duplicates come from three places: SQS redelivery after a visibility timeout, outbox publisher replays (RB-004), and client retries to the `payment-gateway` API.

## How the system protects against them
- API layer: clients must send an `Idempotency-Key` header. The gateway stores keys for 24 hours and returns the original response for a repeated key.
- Processing layer: `payment-processor` records each `paymentId` in the `processed_payments` table with a unique constraint before writing to the ledger, in the same transaction. A duplicate fails the unique constraint and is acknowledged and skipped.
- Consumers of `ledger-events` deduplicate on `eventId` using the `consumed_events` table.

## Symptoms of a failure in this protection
- Customer reports being charged twice.
- Alert `LedgerDuplicateEntrySuspected` fires when two ledger entries share the same `paymentId` and amount within 10 minutes.

## Diagnosis
1. Query the ledger: `SELECT payment_id, count(*) FROM ledger_entries WHERE created_at > now() - interval '1 hour' GROUP BY payment_id HAVING count(*) > 1;`
2. Check whether the duplicate entries have different `paymentId` values for the same order. If so, the merchant sent two separate payments, which is not a platform duplicate.
3. Check recent deployments for changes to the `processed_payments` logic.

## Mitigation
1. Stop the bleeding: if a deployment caused it, roll back (RB-013).
2. Do not reverse entries manually in the database. Raise a refund through the Finance Operations reversal process, which creates compensating ledger entries.
3. Declare SEV-1 if more than 10 customers are affected. See INC-2077 for a previous example.
