# Deployment guide

## Topology
```
Internet --HTTPS--> reverse proxy (host) --> frontend (nginx, 127.0.0.1:18081) --/api--> backend (Spring Boot) --> db (PostgreSQL 16)
```
In production only the frontend container publishes a port, bound to loopback. The API and database are reachable only
inside the compose network (`docker-compose.prod.yml` removes their published ports).

## First deployment
1. Provision a Linux host with Docker Engine and the Compose plugin; clone the repository.
2. Create `.env.production` (never commit it) from `.env.example` and set at least:
   - `DB_PASSWORD` - long random string
   - `JWT_SECRET` - 48+ random bytes, e.g. `openssl rand -base64 48` (startup fails without it in `prod`)
   - `CORS_ALLOWED_ORIGINS` and `APP_BASE_URL` - the public HTTPS origin, e.g. `https://ministry.christforallpeople.org`
   - `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` - first System Administrator (used only while no users exist)
   - `MAIL_ENABLED=true` and `SMTP_*` so password-reset emails and (optional, user-controlled) notification emails are sent
3. Start: `docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.production --profile scan up -d --build`
4. Sign in with the bootstrap account, choose a new password, then remove the bootstrap variables from `.env.production`
   and re-run step 3.
5. Put a TLS-terminating reverse proxy in front (Caddy, nginx or a cloud load balancer) forwarding to `127.0.0.1:18081`
   and setting `X-Forwarded-Proto: https`. Example Caddyfile: `ministry.christforallpeople.org { reverse_proxy 127.0.0.1:18081 }`.
   Add `Strict-Transport-Security` at the proxy once HTTPS works.

## Members portal notes
In-browser recording (camera and microphone) only works over https or on localhost, so terminate TLS in front of the stack on the real domain. Uploads allow up to 150 MB per file (nginx `client_max_body_size 200m`, Spring multipart 150MB); media lives on the same storage volume as documents, so include it in backups. Live broadcasting itself is done on YouTube, Vimeo or Facebook; this system embeds the link and does not host a streaming server.

## Upgrades
`git pull`, then repeat step 3. Liquibase applies new migrations at backend start; migrations only add or widen
(history is never rewritten). Take a backup first.

## Backups and restore
- `./backups/backup.sh` writes `backups/ministrytrack-<UTC timestamp>.sql.gz` and prunes dumps older than `KEEP_DAYS` (30).
  Schedule it: `0 2 * * * cd /opt/ministrytrack && ./backups/backup.sh`. Copy dumps off the host (they contain personal
  and financial data: encrypt them and restrict access).
- `./backups/restore.sh <dump>` drops and recreates the database from a dump after typing `RESTORE`.
  Rehearse a restore on a spare host before relying on it; the backup script was exercised on the development stack,
  the restore script was reviewed but not run against live data.

## Operations
- Health: `GET /actuator/health/readiness` (used by the compose healthcheck).
- Logs: `docker compose logs -f backend`. Sensitive actions are also in the in-app audit log (Administrator, `AUDIT_VIEW`).
- Rotating `JWT_SECRET` signs everyone out.
- Rate limiting of sign-ins is in memory per backend instance: run a single backend replica, or move the limiter to a
  shared store (Redis) before scaling out.
