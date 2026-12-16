# INC-2041 Payments inbound backlog during merchant batch upload

Date: 14 March. Severity: SEV-2. Duration: 47 minutes. Status: Closed.

## Summary
A large merchant uploaded 180,000 payment instructions in one batch at 09:12 UTC. The `payments-inbound` queue grew to 92,000 visible messages and the oldest message age reached 21 minutes. No payments were lost, but settlement for 340 merchants was at risk.

## Timeline
- 09:12 Batch upload starts.
- 09:19 `PaymentsInboundBacklogHigh` fires. On-call starts RB-001.
- 09:24 On-call scales `payment-processor` from 6 to 20 replicas.
- 09:27 `LedgerDbPoolSaturated` fires. Processing slows further because 20 replicas x 20 connections exceeded the ledger connection budget.
- 09:31 On-call scales down to 16 replicas. Pool saturation clears.
- 09:59 Backlog cleared.

## Root cause
The batch upload was not rate-limited, so one merchant's traffic was 15 times normal peak. The first mitigation made things worse because the replica limit of 16 was not documented in RB-001 at the time.

## What went well
- Idempotent processing meant no duplicate charges during the scale changes.

## Action items
1. Document the 16-replica limit in RB-001 and RB-003. Done.
2. Add per-merchant rate limiting of 500 requests per second on batch uploads. In progress.
3. Add an autoscaling policy for `payment-processor` based on queue age, with a hard maximum of 16. Planned.
