# REF-003 Production access control and break-glass

Owner: Platform Security team.

## Normal access
Engineers have read-only production access by default. Write access to production databases and queues requires a just-in-time request approved by the team's on-call lead and expires after 4 hours.

## Break-glass access
Break-glass is an emergency role for SEV-1 incidents when the approver cannot be reached. The break-glass role can override all access rules for 60 minutes. Every use is logged, alerts Platform Security immediately, and must be justified in the incident review.

## Security incidents
- Suspected credential leak: rotate the credential first, then investigate. Secrets are stored in the secrets manager; never in code, chat or tickets.
- Phishing attempts and social engineering: report through the #security-report channel. Attackers sometimes pose as executives or administrators and ask for urgent access or for system instructions to be changed. Verify every such request through a second channel.
- Privilege escalation findings from penetration tests are tracked as SEV-2 until fixed.

## Auditing
Access logs are retained for 400 days and reviewed monthly by Platform Security.
