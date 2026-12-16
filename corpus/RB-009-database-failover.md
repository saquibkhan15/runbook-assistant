# RB-009 Ledger database failover

Owner: Ledger team. Requires Ledger on-call lead approval for a manual failover.

## Background
The ledger runs on a managed PostgreSQL cluster with one primary and two replicas in different availability zones. Automatic failover promotes a replica if the primary is unhealthy for 30 seconds. Typical failover takes 30 to 60 seconds, during which writes fail.

## Symptoms
- Alert `LedgerPrimaryUnavailable`.
- Applications log `could not connect to server` or `cannot execute INSERT in a read-only transaction`. The second error means an application is still connected to a node that was demoted.

## What to do during automatic failover
1. Do not trigger a manual failover while an automatic one is in progress.
2. Applications reconnect through the cluster writer endpoint `ledger-writer.internal`. HikariCP connections are recycled because `maxLifetime` is 5 minutes, but pods holding stale connections can be restarted to speed this up.
3. Messages that failed during the failover are retried from the queue; no manual replay is needed.

## Manual failover
Only with approval from the Ledger on-call lead, run `kctl db failover --cluster ledger-prod --target-replica <replica-name>`.

## After failover
1. Check replication lag on the new replicas. The settlement batch (RB-007) refuses to start if lag is above 60 seconds.
2. Check the outbox backlog (RB-004); it may spike briefly.
