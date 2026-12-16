# RB-001 Payments inbound queue backlog

Owner: Payments Platform team. Severity guide: SEV-2 if backlog age exceeds 10 minutes, SEV-1 if card authorisations are failing.

## Symptoms
- Alert `PaymentsInboundBacklogHigh` fires when the `payments-inbound` queue has more than 5,000 visible messages for 5 minutes.
- Alert `PaymentsInboundOldestMessageAge` fires when the oldest message is older than 300 seconds.
- Merchants report payments stuck in PENDING status. The `payment-gateway` API itself usually stays healthy because it only enqueues work.

## Likely causes
1. The `payment-processor` consumers are failing or crash-looping, so messages are received but never deleted.
2. Consumers are healthy but too few: traffic spike (sales event, batch merchant upload) exceeds consumer throughput.
3. A downstream dependency is slow: the card processor (see RB-006) or the ledger database connection pool (see RB-003). Each message then takes longer, and throughput drops.
4. A poison message is being retried repeatedly. Check the `payments-inbound-dlq` dead-letter queue (see RB-002).

## Diagnosis
1. Open the "Payments Inbound" dashboard and compare messages sent per minute with messages deleted per minute. If sent is much higher than deleted, the consumers are the bottleneck.
2. Check consumer health: `kubectl get pods -n payments -l app=payment-processor`. Look for CrashLoopBackOff or frequent restarts.
3. Check consumer p99 processing time on the dashboard. Normal is under 400 ms. Values above 2 seconds point to a slow dependency; check RB-006 and RB-003.
4. Check whether the receive count for the oldest messages is climbing. A climbing receive count with no deletions means a poison message or a consistent processing error.

## Mitigation
1. If consumers are healthy but saturated, scale out: `kubectl scale deployment payment-processor -n payments --replicas=12`. The maximum safe replica count is 16, limited by the ledger database connection pool (see RB-003). Do not exceed 16.
2. If consumers are crash-looping after a recent deployment, roll back using RB-013.
3. If one slow dependency is the cause, mitigate that dependency first. Scaling consumers against a slow dependency makes it worse.
4. Do NOT purge the `payments-inbound` queue. Every message is a customer payment.

## Recovery and follow-up
- Backlog is cleared when visible messages drop below 500 and the oldest message age is under 60 seconds.
- Scale consumers back to the baseline of 6 replicas after the backlog clears and traffic returns to normal.
- Open an incident review if the backlog age exceeded 10 minutes. Example: INC-2041.
