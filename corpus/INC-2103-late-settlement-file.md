# INC-2103 Late settlement file after database failover

Date: 19 August. Severity: SEV-2. Duration: 3 hours 10 minutes. Status: Closed.

## Summary
An automatic ledger failover at 00:41 UTC left the new read replica rebuilding, with replication lag above 15 minutes. The settlement batch at 01:00 UTC refused to start with `LedgerSnapshotNotReady`. The file was produced at 04:52 UTC, eight minutes before the bank's 05:00 UTC collection.

## Timeline
- 00:41 Automatic failover of the ledger primary (RB-009).
- 01:00 Settlement batch fails with `LedgerSnapshotNotReady`.
- 01:05 `SettlementBatchFailed` fires but is routed to a low-priority channel and missed.
- 04:00 `SettlementFileMissing` fires and pages the Settlement on-call.
- 04:31 Replica lag recovered; batch re-run with `kctl settlement rerun`.
- 04:52 File delivered.

## Root cause
The batch alert was routed with low priority, so nobody acted for three hours. The batch's safety check worked as intended.

## Action items
1. Route `SettlementBatchFailed` to the Settlement on-call pager. Done.
2. Allow the batch to read from the primary when replica lag is high, with a row limit. Rejected: risk to the primary during peak.
3. Add replica lag to the RB-009 post-failover checklist. Done.
