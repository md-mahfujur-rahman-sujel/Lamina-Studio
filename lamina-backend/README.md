# Lamina Marketplace Backend (Spring Boot + Kotlin + PostgreSQL)

Standalone REST API service (`v1`) for the Lamina Theme Marketplace and Creator Ecosystem.

## Implemented API capabilities
- BCrypt password hashing, JWT Bearer auth, creator profile editing, account theme/key summaries.
- Theme upload validation and publishing for Standard Theme Package v2, catalog browse/detail/download, search/category/sorting, ZIP SHA-256 re-verification, and duplicate version rejection.
- ClamAV `INSTREAM` scanning is required before publication. Infected archives are rejected, scanner outages fail closed, and legacy or previously unscanned versions remain hidden until an administrator rescans them. The backend streams ZIP bytes to a private `clamd` TCP endpoint; that protocol is not encrypted or authenticated, so keep it on localhost or a trusted private network. [ClamAV protocol documentation](https://docs.clamav.net/manual/Usage/ClamdProtocol.html).
- ECDSA P-256 public key registration/revocation; signatures are checked against the exact archive bytes. Root-capable packages require a trusted signature and remain hidden in moderation review.
- Creator listing metadata edit/withdraw, persisted user ratings/favorites, and authenticated persisted abuse reports.
- Admin-only root-package review queues and approval/rejection actions; approvals recheck the stored archive digest, registered key status, and signature before exposing a root-capable listing. Admin-only abuse-report review queues and resolution endpoints.
- Declared compatibility is kept separate from device-tested reports. Signed compatibility evidence submissions stay pending until an administrator reviews and approves them; approval rechecks the canonical report digest and publisher signature before creating a device-tested record. This signature identifies the submitting account and does not prove hardware identity.
- Admin-only queues and actions for root package review, compatibility evidence review, and abuse reports. Studio exposes these queues to accounts with the server-provided `ADMIN` role; authorization remains enforced by the backend.
- Email password recovery uses 256-bit random one-time tokens, stores only SHA-256 digests, expires in 30 minutes, consumes tokens atomically, and revokes existing JWTs by credential version. Requests have a non-enumerating response. Delivery remains disabled until SMTP and a trusted HTTPS Studio reset URL are configured.
- Shared Redis rate limits cover login (10/5 min per client IP), registration (5/hour), password reset (5/hour), publishing (10/hour), and general API traffic (120/min). If Redis is unavailable, API requests fail closed with HTTP 503. Forwarded IP headers are considered only when the immediate peer matches configured `TRUSTED_PROXY_CIDRS`.
- Object storage can use the local filesystem or a MinIO/S3-compatible bucket. The MinIO adapter validates object keys, caps downloads/uploads to the package limit, and creates the configured bucket on first use. Filesystem storage remains the local default; select MinIO with `LAMINA_STORAGE_BACKEND=minio` and provide credentials.
- Explicit origin CORS allowlist (`lamina.web.allowed-origins`). No payment processing is enabled.

This is an early marketplace API, not a production marketplace. The S3-compatible MinIO adapter is implemented but has not been validated against a live object store in this environment. Verified hardware attestation remains unfinished. Visual themes can be published unsigned when no local Studio key is available; root-capable publishing remains signature-gated and subject to admin review.

To enable account recovery, configure SMTP and set `LAMINA_RECOVERY_ENABLED=true`, `LAMINA_PASSWORD_RESET_URL` to the HTTPS Studio URL, and `LAMINA_RECOVERY_FROM`. The reset token is placed in the URL fragment so it is not sent in HTTP requests. See `.env.example`. Never use production secrets from that example. `docker compose up -d` starts PostgreSQL, MinIO, Redis, and the official ClamAV image; their published ports are bound to loopback. MinIO uses its local development root account, so configure a dedicated least-privilege service account before any shared deployment. Wait for ClamAV's signature database initialization before publishing. Configure ClamAV's `StreamMaxLength` above the backend package limit. In production, use private, access-controlled Redis and ClamAV endpoints and configure trusted proxy CIDRs explicitly. Production requires TLS termination, managed secrets, backups/restore drills, monitoring, email deliverability, and a deployment-specific review; none has been performed here.

The local PostgreSQL migrations are enabled in the application, but were not exercised against PostgreSQL in the current environment. Backend tests use H2/fakes for deterministic behavior; live PostgreSQL, Redis, ClamAV, MinIO, and SMTP integration remain environment checks.

## Local Run
```bash
docker compose up -d
export LAMINA_JWT_SECRET="<32+ byte random secret>"
./gradlew bootRun
```

