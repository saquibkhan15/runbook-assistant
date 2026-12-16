# RB-010 TLS certificate expiry

Owner: Platform Security team.

## Symptoms
- Alert `CertificateExpiringSoon` fires 21 days before expiry, and `CertificateExpiryCritical` fires 3 days before.
- If a certificate has already expired, clients see TLS handshake failures, and merchants receive `certificate has expired` errors.

## Which certificates are covered
- Public API certificate for `api.kestrelpay.example`, managed by the certificate manager and renewed automatically 30 days before expiry.
- Mutual TLS client certificate used to call the Acquirer API. This one is NOT renewed automatically: it is issued by the acquirer and must be requested manually.

## Mitigation
1. For the public API certificate, check the certificate manager renewal status. Automatic renewal usually fails because the DNS validation record was removed. Re-create the validation CNAME record and retry the renewal.
2. For the Acquirer mTLS certificate, raise a renewal request with the acquirer at least 14 days before expiry. Store the new certificate in the secrets manager under `acquirer/mtls/current`. The `payment-processor` reloads it within 10 minutes without a restart.
3. Never commit certificates or private keys to Git, and never paste them into chat or tickets.
