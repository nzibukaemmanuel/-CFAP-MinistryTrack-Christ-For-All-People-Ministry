# Security model

## Authentication
BCrypt (cost 12), password policy (10-128 chars, upper/lower/digit), account lockout after repeated failures,
forced password change for generated passwords, 15-minute JWT access token held in memory only, rotating refresh token
in an HttpOnly, SameSite=Strict cookie (Secure in production) guarded by a custom CSRF header, reset tokens stored hashed.
Sign-ins are rate limited (30/min/address, 10/min/address+account) and the failure message never reveals whether an account exists.

## Authorization
Five roles map to permissions seeded in Liquibase; the backend re-checks every action and resource (a leader sees only their
ministry, a coordinator only assigned activities). The UI only hides what the server would refuse. Existence is hidden with 404 where a
403 would leak it.
**The System Administrator deliberately has no finance, individual-attendance, outreach, analytics or export permission**
(technical administration is separated from pastoral and financial data). This is covered by backend tests and a Playwright test.

## Data protection
- DTOs only; JPA entities never leave the service layer.
- History is append-only: budgets, spending, attendance and outreach records are voided with a reason, not deleted.
- Named attendance reads, exports and other sensitive actions are written to the audit log.
- Confidential outreach narratives are visible only to their author and church leadership; anonymous feedback stores no user id.
- Exports neutralise spreadsheet formula injection (cells starting with `= + - @` are prefixed).
- No secrets in the repository; `prod` has no defaults for secrets and refuses to start without them.

- A deactivated account is refused on the very next request (`ActiveAccountFilter`), not after the token expires.
- Uploads: random storage keys, sanitised names, allow-listed types with content check, downloads as attachments with `nosniff`.

## Transport and browser hardening
nginx and the API send `Content-Security-Policy` (`default-src 'self'`, `script-src 'self'`, `frame-ancestors 'none'`),
`X-Content-Type-Options`, frame-deny and a strict referrer policy. Swagger/OpenAPI is disabled in `prod`. Only `/actuator/health` is exposed.
Phase 10 end-to-end testing found and fixed two CSP-related defects: critical-CSS inlining and the inline theme script were
blocked, leaving pages unstyled. Both assets are now external files.

## Verification
- `SecurityHardeningTest` enumerates every mapped `/api/` endpoint and asserts 401 for anonymous callers (only the documented public ones are exempt), CORS refusal for unknown origins, and no stack traces in errors.
- Module tests cover the role matrix; Playwright covers the admin boundary in the real UI.
- `npm audit --omit=dev` on the frontend: 0 vulnerabilities at the time of Phase 10. CI fails on high severity.

## Known limitations
- Uploaded files are not virus-scanned (type allow-list and magic-byte check only); add ClamAV before opening uploads to many users.
- The sign-in rate limiter and lockout counters of the limiter are per instance (in memory).
- Two tabs refreshing at the same moment can invalidate the rotated refresh token and sign the user out.
- Report attachments and expense receipts are not implemented yet (activity documents are).
- No independent penetration test has been performed; commission one before handling real data at scale.
