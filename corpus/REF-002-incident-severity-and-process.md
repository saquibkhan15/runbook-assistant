# REF-002 Incident severity levels and process

## Severity levels
- SEV-1: customer money at risk or payments failing for more than 5% of traffic. Incident commander required. Status page update within 15 minutes.
- SEV-2: degraded service, delayed processing or a single critical merchant affected. Status page update within 30 minutes if merchants are affected.
- SEV-3: minor impact or a workaround exists. Handled in business hours.

## Process
1. Declare the incident in #incidents with `/incident declare`. This creates a channel `#incident-<number>`.
2. Assign roles: incident commander, communications lead, and operations lead.
3. Post updates every 30 minutes for SEV-1 and every 60 minutes for SEV-2.
4. After resolution, write an incident review within 5 business days for SEV-1 and SEV-2.

## Incident reviews
Reviews are blameless. They record the timeline, root cause, what went well, and action items with owners. Reviews are stored with the prefix INC.
