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
5. HTTPS: set `DOMAIN=ministry.christforallpeople.org` in `.env.production` and add `--profile https` to step 3. The bundled Caddy service (`ops/Caddyfile`) gets and renews the certificate automatically; ports 80 and 443 must reach the host. If you prefer your own proxy, put a TLS-terminating reverse proxy in front (Caddy, nginx or a cloud load balancer) forwarding to `127.0.0.1:18081`
   and setting `X-Forwarded-Proto: https`. Example Caddyfile: `ministry.christforallpeople.org { reverse_proxy 127.0.0.1:18081 }`.
   Add `Strict-Transport-Security` at the proxy once HTTPS works.

## Members portal notes
In-browser recording (camera and microphone) only works over https or on localhost, so terminate TLS in front of the stack on the real domain. Uploads allow up to 150 MB per file (nginx `client_max_body_size 200m`, Spring multipart 150MB); media lives on the same storage volume as documents, so include it in backups. Live broadcasting itself is done on YouTube, Vimeo or Facebook; this system embeds the link and does not host a streaming server.

## Upgrades
`git pull`, then repeat step 3. Liquibase applies new migrations at backend start; migrations only add or widen
(history is never rewritten). Take a backup first.

## Backups and restore
- `./backups/backup.sh` writes `backups/ministrytrack-<UTC timestamp>.sql.gz` (database) and `backups/ministrytrack-files-<UTC timestamp>.tar.gz` (uploaded documents and portal media), and prunes files older than `KEEP_DAYS` (30). Both are needed for a full restore.
  Schedule it with `./ops/install-backup-schedule.sh` (nightly 02:00 cron entry, output in `backups/backup.log`; `BACKUP_TIME="30 3"` changes the time). `./ops/check-backup.sh` exits 1 if the newest database or files backup is missing, empty or older than 26 hours: run it from your monitoring. Copy the files off the host (they contain personal and financial data: encrypt them and restrict access).
- `./backups/restore.sh <dump> [files-archive]` drops and recreates the database after typing `RESTORE`, and unpacks the files archive.
  Rehearse with `RESTORE_DB=restore_check ./backups/restore.sh <dump>`: it loads into a throw-away database and never touches live data. This rehearsal was run on 2026-12-22 and all compared tables matched.

## Operations
- Health: `GET /actuator/health/readiness` (used by the compose healthcheck).
- Logs: `docker compose logs -f backend`. Sensitive actions are also in the in-app audit log (Administrator, `AUDIT_VIEW`).
- Rotating `JWT_SECRET` signs everyone out **and makes stored two-step sign-in secrets unreadable** (they are encrypted with a key derived from it): afterwards, reset two-step sign-in for each affected person (Users, row menu). Keep recovery codes in mind: they are independent of the secret.
- Rate limiting of sign-ins is in memory per backend instance: run a single backend replica, or move the limiter to a
  shared store (Redis) before scaling out.
