# RB-003 Ledger database connection pool exhaustion

Owner: Ledger team.

## Symptoms
- Alert `LedgerDbPoolSaturated` fires when HikariCP active connections stay at the maximum for 2 minutes.
- Logs in `ledger-service` and `payment-processor` show `Connection is not available, request timed out after 3000ms`.
- Payment processing slows and the `payments-inbound` queue may start to grow (see RB-001).

## Background
The ledger PostgreSQL primary allows 400 connections in total. Each `payment-processor` pod uses a pool of 20 connections, and `ledger-service` uses 80 in total across its pods. That is why `payment-processor` must not exceed 16 replicas: 16 x 20 = 320, plus 80 for `ledger-service`, equals the 400 limit.

## Diagnosis
1. Check pool metrics on the "Ledger DB" dashboard: active, idle and pending connections per service.
2. Check for long-running queries: run `SELECT pid, now() - query_start AS age, state, query FROM pg_stat_activity WHERE state <> 'idle' ORDER BY age DESC LIMIT 20;` on the read replica first, then the primary if needed.
3. Check for lock waits: a long transaction holding row locks on the `ledger_entries` table blocks other writers and keeps their connections busy.

## Mitigation
1. If a single runaway query or session is holding locks, cancel it with `SELECT pg_cancel_backend(<pid>);`. Use `pg_terminate_backend` only if cancel does not work within 30 seconds.
2. If load is the cause, reduce pressure: scale `payment-processor` down to 10 replicas temporarily. The backlog will grow but payments will not fail.
3. Do not raise `maximumPoolSize` during an incident. It moves the bottleneck to the database and can exhaust the 400-connection limit.

## Follow-up
Record the slow query in the incident review and ask the Ledger team to add an index or a statement timeout.
