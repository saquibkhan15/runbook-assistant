# REF-001 Service catalog and escalation contacts

## Services
- `payment-gateway`: public payments API. Validates requests, stores idempotency keys in Redis, enqueues to `payments-inbound`. Owner: Payments Platform.
- `payment-processor`: consumes `payments-inbound`, calls the Acquirer API, writes to the ledger. Owner: Payments Platform.
- `ledger-service`: double-entry ledger on PostgreSQL, publishes `ledger-events` through the outbox. Owner: Ledger team.
- `outbox-publisher`: publishes rows from `outbox_events`. Owner: Ledger team.
- `settlement-worker`: nightly settlement batch. Owner: Settlement team.
- `notification-service`: merchant webhooks and customer receipts. Owner: Merchant Integrations.

## Queues and topics
- `payments-inbound` (queue), visibility timeout 60 seconds, maxReceiveCount 5, dead-letter queue `payments-inbound-dlq`.
- `ledger-events` (topic), consumed by `notification-service` and `settlement-worker`.

## Escalation
1. Primary on-call for the owning team, paged automatically by alerts.
2. Secondary on-call if the primary does not acknowledge within 10 minutes.
3. On-call lead for the team for approvals such as feature flag failover or manual database failover.
4. Incident commander rota for any SEV-1.

Contact channels: #payments-oncall, #ledger-oncall, #settlement-oncall, #integrations-oncall.
