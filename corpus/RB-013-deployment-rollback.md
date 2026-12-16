# RB-013 Deployment rollback

Owner: Platform Engineering.

## When to roll back
Roll back first and investigate afterwards when an incident starts within 60 minutes of a deployment to an affected service. Rolling back is preferred over a forward fix during an active incident.

## Steps
1. Identify the previous good release: `kctl releases list --service <service> --limit 5`.
2. Roll back: `kctl releases rollback --service <service> --to <release-id>`. This uses the same blue/green mechanism as a normal deployment and takes about 5 minutes.
3. Watch error rate and latency for 15 minutes on the service dashboard.
4. Announce the rollback in #incident-<number> and in #deployments.

## Database migrations
If the release included a database migration, check that the migration is backward compatible before rolling back. Kestrel requires expand-and-contract migrations, so the previous release should still work with the new schema. If it does not, escalate to the owning team's on-call lead before rolling back.

## Freeze
After a rollback, the service is frozen for deployments until the incident review is complete, unless the on-call lead approves a fix.
