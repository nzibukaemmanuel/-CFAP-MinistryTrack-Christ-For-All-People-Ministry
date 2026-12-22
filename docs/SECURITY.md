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
**By decision of the church (2026-12-22) the System Administrator holds every permission** and sees everything, including named attendance,
finance, outreach and exports (migration `016-admin-full-access`). Because that account is so powerful: use a strong unique password, keep the number of
administrators small, and review the audit log. Other roles stay scoped (a leader sees only their department, a coordinator only assigned activities).
A report draft stays private to its author until submitted. Covered by backend tests and a Playwright test.

## Uploads and feedback
- Uploads are checked by type allow-list, magic bytes and size, then scanned by ClamAV when `CFAP_SCAN_ENABLED=true` (fail-closed: if the scanner is unreachable the upload is refused). Enable with `--profile scan`.
- General feedback can be sent anonymously; no user id is stored with an anonymous message, so it cannot be traced.

## Members portal (public)
Only `/api/v1/public/portal/**` is open. It exposes published, unexpired posts and approved upcoming events with title, department, time and place only: never budgets, attendance, people or reports. Media is served only while its post is published. Uploads are limited to PNG, JPG, WEBP, GIF, MP4, MOV, WEBM, MP3, M4A, OGG and WAV, are checked by file signature as well as extension, and go through the virus scanner. Live links are accepted only for https YouTube, Vimeo and Facebook video addresses, and the page embeds a server-rebuilt address, never the typed one. The CSP allows frames only from those three hosts; Permissions-Policy allows camera and microphone for this site only. Caveat: ClamAV's default StreamMaxLength (about 25 MB) rejects larger videos while scanning is enabled; raise it in clamd.conf (and the upload limits) if you need long recordings.

## Live stream and attachments
The notification stream requires the same bearer token as the rest of the API and only ever carries the signed-in user's own notifications; at most five open streams per user. Portal files (documents) are checked by extension and file signature, virus-scanned and always served as attachments. nginx does not buffer the stream and allows it to stay open.

## Photo privacy
Every PNG or JPEG uploaded to the portal is decoded and written again: it is turned upright using the camera's orientation, shrunk to at most 1600 pixels on its longest side, and saved without any metadata, so GPS position and camera details never reach the public. A file that cannot be decoded is refused, and a photo of more than 40 million pixels is refused before decoding. GIF and WEBP files are stored as sent. Documents attached to activities are not re-encoded.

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
- Activity documents, report attachments and expense receipts are the only upload paths.
- No independent penetration test has been performed; commission one before handling real data at scale.

## Two-step sign-in (authenticator app)
- **How it works.** After the password, a person enters a 6-digit code from an authenticator app (RFC 6238 TOTP: SHA-1, 30-second steps, one step of clock drift allowed). Until the code is proven, no session, refresh cookie or access token exists; the password step only yields a one-time challenge (stored hashed, valid 5 minutes, 5 attempts).
- **Replay.** The last accepted time-step is stored per account, so a code can be used once. Wrong codes count toward the same account lockout as wrong passwords, and the rate limiter applies.
- **Secrets at rest.** The authenticator secret is encrypted with AES-256-GCM. The key is derived from `JWT_SECRET`, so no extra secret is managed. **Changing `JWT_SECRET` makes stored secrets unreadable**: affected people then get `MFA_SECRET_UNREADABLE` and an administrator must reset their two-step sign-in (Users, row menu). Plan a JWT_SECRET rotation together with that.
- **Recovery codes.** Ten one-time codes are shown once at setup; only their hashes are stored, and a used code is marked, not deleted. Getting new codes replaces all old ones.
- **Turning it off** needs the password and a code, and is refused while the church requires it for everyone.
- **Administrator reset** (permission USER_MANAGE) clears someone's two-step sign-in and signs them out everywhere, and is audited (`MFA_RESET`). It is refused for your own account, so a hijacked session cannot disable its own second factor.
- **Required for everyone.** Settings > "Require two-step sign-in for everyone". While it is on, a person without it can sign in but every endpoint except setup, change-password, me and logout answers `403 MFA_SETUP_REQUIRED`. The switch refuses to turn on until the administrator has enrolled, so they cannot lock themselves out.
- **Audit.** `MFA_ENABLED`, `MFA_DISABLED`, `MFA_RECOVERY_CODES_REGENERATED`, `MFA_RESET`, plus failed codes in the sign-in history (`BAD_MFA_CODE`).
- **Not covered.** Hardware keys (WebAuthn) and SMS codes are not offered. Password reset by email does not bypass the second step.

## Public forms (sign-up, prayer, registration)
- Every public form needs a signed, single-use sum (HMAC with a key derived from `JWT_SECRET`, 15-minute life), an empty hidden field, and passes a per-address limit (6 per 10 minutes). In-memory and single-instance, like the sign-in limiter. This stops casual bots; it is not a CAPTCHA, so a determined attacker with a script that reads the sum can still submit slowly.
- Event sign-ups keep a name and one contact with the time of consent; both are blanked 30 days after the event (nightly job), the head-count stays. Only people who look after the event can read them.
- Prayer requests are readable only with `PRAYER_MANAGE`. Notifications never contain the request text. Closing a request deletes the contact. Every status change is audited.
- Registration always answers "received" so the form cannot reveal who has an account. The new account is disabled until a `USER_MANAGE` holder approves it, holds only the Ministry Member role, and a pending account that signs in is told so (after a correct password only).
- The map link on the home page must be `https://`; it opens with `noopener noreferrer`.

## Pastoral care
Care items name real people and their needs, so only `CARE_MANAGE` holders (System Administrator, Pastor) can read or write them; everyone else gets 403. Notes are append-only, items are closed rather than deleted, reopening keeps the earlier outcome in the history, and every change is audited. The assignment notification never contains the person's name or the details.
