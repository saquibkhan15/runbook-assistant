# RB-004 Outbox publisher lag

Owner: Ledger team.

## Background
`ledger-service` uses the transactional outbox pattern. When a ledger entry is written, an event row is inserted into the `outbox_events` table in the same database transaction. The `outbox-publisher` polls that table every 500 ms, publishes events to the `ledger-events` topic, and marks rows as published. This guarantees that an event is published if and only if the ledger change was committed.

## Symptoms
- Alert `OutboxUnpublishedBacklog` fires when more than 2,000 rows in `outbox_events` have `published_at IS NULL` for 5 minutes.
- Downstream consumers (`notification-service`, `settlement-worker`) see delayed events. Customers may get receipts late.

## Diagnosis
1. Count unpublished rows: `SELECT count(*), min(created_at) FROM outbox_events WHERE published_at IS NULL;`
2. Check `outbox-publisher` logs for publish errors such as `AccessDenied` or throttling responses from the topic.
3. Check whether only one publisher instance is active. The publisher uses a leader lock (`pg_try_advisory_lock(4242)`) so that only one instance publishes at a time. If the leader is stuck, others will not take over until its database session ends.

## Mitigation
1. If the leader is stuck, restart the leader pod: `kubectl delete pod -n ledger <outbox-publisher-leader-pod>`. Another instance acquires the advisory lock within seconds.
2. If publishing fails because of throttling, reduce the publisher batch size from 500 to 100 with the `OUTBOX_BATCH_SIZE` setting and redeploy.
3. Never delete rows from `outbox_events` to clear the backlog. That loses events permanently.

## Duplicate events
The outbox publisher gives at-least-once delivery. If it crashes after publishing but before marking rows as published, the same events are published again. Consumers must be idempotent; see RB-005.
