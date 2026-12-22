# Security review checklist

For an independent reviewer. Tick each item and note findings. Reference: `docs/SECURITY.md`.

## Authentication
- [ ] Passwords BCrypt (cost 12); policy 10+ chars, upper, lower, digit; forced change at first sign-in
- [ ] Access token 15 min; refresh token rotating, HttpOnly + Secure + SameSite cookie, revoked on logout
- [ ] Login rate limit (30/min per IP, in memory). Note: not shared between server instances
- [ ] Deactivated users refused immediately (`ActiveAccountFilter`)
- [ ] Password-reset tokens single use, expiring, never logged in production

## Authorization
- [ ] Every controller method has a permission or ownership check on the server (try each endpoint without a token, with another role)
- [ ] The System Administrator holds all permissions by church decision (migration 016): confirm the account list is small and audited
- [ ] Leader sees only own department; coordinator only assigned activities; draft reports private to author
- [ ] Unknown or forbidden ids return 404/403 without leaking existence

## Data and uploads
- [ ] DTOs only, no entities in responses; no secrets in the repo (`git log -p` search for keys)
- [ ] Upload allow-list, magic-byte check, 10 MB limit, random storage names, files served with the stored content type
- [ ] ClamAV scanning enabled in production (`SCAN_ENABLED=true`, `--profile scan`) and fail-closed
- [ ] Anonymous feedback stores no user id
- [ ] Money, attendance and outreach records are voided with a reason, never deleted; audit log covers sensitive actions

## Transport and headers
- [ ] HTTPS at `ministry.christforallpeople.org`, `COOKIE_SECURE=true`, HSTS at the reverse proxy
- [ ] CSP `script-src 'self'`, frame and referrer headers, CORS limited to the site origin
- [ ] Database and API ports bound to 127.0.0.1; only the proxy is public

## Operations
- [ ] `.env.production` permissions restricted; JWT secret 32+ random chars; default admin password changed
- [ ] Backups run and a restore has been rehearsed (`backups/restore.sh`)
- [ ] Dependencies scanned (CI); images updated regularly
- [ ] Optional: independent penetration test, shared (Redis) rate limiter
