# RB-002 Dead-letter queue handling

Owner: Payments Platform team.

## When to use this runbook
Use this when alert `PaymentsDlqNotEmpty` fires. It fires when the `payments-inbound-dlq` queue contains at least one message. Messages land in the DLQ after 5 failed receive attempts (maxReceiveCount = 5) on `payments-inbound`.

## Inspect the messages
1. Use the internal tool to peek without deleting: `kctl dlq peek --queue payments-inbound-dlq --limit 10`.
2. Record the `paymentId`, `merchantId` and the `failureReason` attribute for each message.
3. Group the failures. A single repeated `failureReason` usually means a code or configuration bug, not bad data.

## Decide what to do
- Validation failure (for example `INVALID_CURRENCY` or `MISSING_MERCHANT`): the message will never succeed. Raise it with the merchant support team and archive it with `kctl dlq archive`.
- Transient failure (for example `PROCESSOR_TIMEOUT` or `DB_CONNECTION_TIMEOUT`): the message is safe to redrive once the underlying problem is fixed.
- Unknown failure: do not redrive. Escalate to the Payments Platform on-call secondary.

## Redrive safely
1. Confirm the root cause is fixed first. Redriving into a still-broken consumer only refills the DLQ.
2. Redrive in small batches: `kctl dlq redrive --queue payments-inbound-dlq --batch-size 50`.
3. Redrive is safe against double charging because `payment-processor` is idempotent on `paymentId`: a payment that already reached the ledger is detected and skipped (see RB-005).
4. Watch the DLQ count and the processor error rate for 10 minutes after each batch.

## Retention
Messages stay in the DLQ for 14 days. Anything older is lost, so a non-empty DLQ must be resolved within the same business week.
