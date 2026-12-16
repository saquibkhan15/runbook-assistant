# INC-2077 Duplicate charges after processor deployment

Date: 2 June. Severity: SEV-1. Duration: 1 hour 52 minutes. Status: Closed.

## Summary
After a `payment-processor` release, 212 customers were charged twice. The release moved the insert into `processed_payments` into a separate transaction from the ledger write to "reduce lock time". When pods restarted during the rollout, messages were redelivered after the ledger write but before the idempotency record was committed, so they were processed again.

## Timeline
- 10:05 Release 4.18.0 deployed.
- 10:40 `LedgerDuplicateEntrySuspected` fires.
- 10:52 Customer support reports duplicate charges. SEV-1 declared.
- 11:03 Rolled back to 4.17.2 using RB-013. Duplicates stop.
- 11:57 Finance Operations starts refunds through the reversal process.

## Root cause
The idempotency check and the ledger write must be in the same database transaction. Splitting them created a window in which a crash or redelivery produced a second ledger entry.

## Action items
1. Add an integration test that kills the consumer between the two writes and checks for duplicates. Done.
2. Add a unique constraint on `ledger_entries(payment_id, entry_type)` as a second line of defence. Done.
3. Require Payments Platform review for any change to transaction boundaries in `payment-processor`. Done.
