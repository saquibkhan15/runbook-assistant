# RB-012 Merchant webhook delivery failures

Owner: Merchant Integrations team.

## Background
`notification-service` sends payment status webhooks to merchant endpoints. Each webhook is signed with HMAC-SHA256 using the merchant's webhook secret, sent in the `Kestrel-Signature` header. Failed deliveries are retried for up to 24 hours with exponential backoff.

## Symptoms
- Alert `WebhookFailureRateHigh` fires when more than 20% of webhook deliveries fail for a single merchant over 15 minutes.
- Merchant reports missing payment status updates.

## Diagnosis
1. Look up the merchant in the webhook console and check the last HTTP status codes.
2. HTTP 401 or 403 usually means the merchant is failing signature verification, often after rotating their webhook secret on one side only.
3. HTTP 5xx or timeouts mean the merchant endpoint is down. That is the merchant's issue, not a Kestrel incident.
4. If failures affect many merchants at once, check `notification-service` health and the `ledger-events` consumer lag first.

## Mitigation
1. For signature failures, guide the merchant to re-sync their webhook secret in the merchant dashboard.
2. After the merchant fixes their endpoint, replay missed webhooks: `kctl webhooks replay --merchant <merchantId> --since <timestamp>`.
3. Webhooks failing for more than 24 hours are dropped. Merchants can still fetch status through `GET /v1/payments/{id}`.
