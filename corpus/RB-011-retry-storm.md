# RB-011 Retry storm

Owner: Payments Platform team.

## What it is
A retry storm happens when many clients or consumers retry failed calls at the same time, multiplying load on a dependency that is already struggling. It can turn a short dependency slowdown into a long outage.

## Symptoms
- Request rate to a dependency rises sharply while its success rate falls.
- The same message IDs appear repeatedly in consumer logs.
- The circuit breaker for the dependency keeps flipping between open and half-open.

## Diagnosis
1. Compare requests per second to the dependency with incoming payment volume. If dependency calls grow much faster than payments, retries are multiplying traffic.
2. Check that retry settings match the standard: maximum 3 in-process retries, exponential backoff starting at 200 ms, with full jitter.
3. Check that the circuit breaker is enabled for the dependency (see RB-006).

## Mitigation
1. Reduce load first: scale `payment-processor` down to 4 replicas so fewer consumers retry at once.
2. Extend the SQS visibility timeout on `payments-inbound` from 60 to 180 seconds so failed messages wait longer before they are redelivered.
3. If a client service is retrying without jitter, ask its owners to deploy the fix or temporarily rate-limit it at the gateway.
4. Once the dependency recovers, restore normal settings one at a time and watch error rates.
