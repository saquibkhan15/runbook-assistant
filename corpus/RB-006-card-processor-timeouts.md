# RB-006 Card processor timeouts

Owner: Payments Platform team.

## Symptoms
- Alert `CardProcessorTimeoutRate` fires when more than 5% of calls to the external card processor (Acquirer API) time out over 5 minutes.
- `payment-processor` logs show `PROCESSOR_TIMEOUT` after the 8-second client timeout.
- Payment processing slows down and the `payments-inbound` backlog grows (RB-001).

## Diagnosis
1. Check the Acquirer status page link in the "External Dependencies" dashboard.
2. Compare timeout rates across card networks. If only one network is affected, the problem is likely on the acquirer side.
3. Check the circuit breaker state metric `resilience4j_circuitbreaker_state{name="acquirer"}`.

## How the circuit breaker behaves
The `acquirer` circuit breaker opens when 50% of the last 100 calls fail or time out. While open, calls fail immediately with `PROCESSOR_UNAVAILABLE` for 30 seconds, then a few trial calls are allowed (half-open). Failed payments are retried from the queue with exponential backoff: 10 seconds, 30 seconds, 90 seconds, then the message goes to the DLQ after 5 attempts.

## Mitigation
1. If the acquirer has a confirmed outage, enable the secondary acquirer route: set feature flag `acquirer.failover.enabled=true` in the flag service. Only the Payments Platform on-call lead may change this flag.
2. Do not raise the client timeout above 8 seconds. Longer timeouts hold consumer threads and database connections and reduce throughput for everyone.
3. Do not scale `payment-processor` out during an acquirer outage. It increases load on a struggling dependency (see RB-011).

## Recovery
Disable the failover flag after the acquirer has been healthy for 30 minutes. Redrive DLQ messages with `PROCESSOR_TIMEOUT` using RB-002.
