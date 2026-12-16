# RB-008 Payment gateway high latency

Owner: Payments Platform team.

## Symptoms
- Alert `GatewayP99LatencyHigh` fires when `payment-gateway` p99 latency is above 1,500 ms for 10 minutes. Normal p99 is about 250 ms.
- Merchants report slow checkout or HTTP 504 responses from the load balancer, which has a 30-second idle timeout.

## Diagnosis
1. Check whether latency is high for all endpoints or only one. `POST /v1/payments` only validates and enqueues, so it should stay fast even when processing is slow.
2. Check the Redis cache used for idempotency keys: high Redis latency or evictions slow every request. Metric: `redis_commands_duration_seconds`.
3. Check CPU throttling on gateway pods: `kubectl top pods -n payments -l app=payment-gateway`.
4. Check whether a recent deployment changed request validation or added a synchronous call.

## Mitigation
1. If pods are CPU-throttled, scale out: `kubectl scale deployment payment-gateway -n payments --replicas=10`. The gateway has no database connection limit concern because it does not connect to the ledger.
2. If Redis is the cause, check memory: evictions mean the `maxmemory` limit was reached. Increase it through the platform team; do not flush Redis, because that deletes idempotency keys and allows duplicate payments (RB-005).
3. If a deployment caused the regression, roll back with RB-013.
