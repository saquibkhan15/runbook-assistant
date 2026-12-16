# RB-007 Settlement batch failure

Owner: Settlement team.

## Background
`settlement-worker` runs the nightly settlement batch at 01:00 UTC. It aggregates the previous day's captured payments per merchant and writes a settlement file to the `kestrel-settlement-files` bucket. The bank collects the file at 05:00 UTC. A missed file delays merchant payouts by one business day.

## Symptoms
- Alert `SettlementBatchFailed` fires if the batch job exits with a non-zero code.
- Alert `SettlementFileMissing` fires at 04:00 UTC if no file exists for the previous day.

## Diagnosis
1. Check the job logs: `kubectl logs -n settlement job/settlement-batch-<date>`.
2. Common failure reasons:
   - `LedgerSnapshotNotReady`: the ledger read replica lag is above 60 seconds, so the batch refuses to start. See RB-009 if the replica is unhealthy.
   - `MerchantConfigMissing`: a new merchant has no settlement account configured.
   - Out-of-memory: very large merchants in one partition.

## Mitigation
1. The batch is idempotent per settlement date. It is safe to re-run: `kctl settlement rerun --date <YYYY-MM-DD>`. A re-run overwrites the file for that date and never double-counts payments.
2. For `MerchantConfigMissing`, re-run with `--skip-merchant <merchantId>` and raise a ticket with Merchant Onboarding.
3. For out-of-memory failures, re-run with `--partitions 32` instead of the default 8.
4. If the file cannot be produced before 05:00 UTC, notify Finance Operations through the #finops-urgent channel so they can inform the bank.
