# Go-live checklist

Tick each line before real members use the system. Items marked **needs you** cannot be done by the code alone.

## Before the first start
- [ ] **needs you** A Linux server with Docker and the domain `ministry.christforallpeople.org` pointing at it (ports 80 and 443 open).
- [ ] `.env.production` created from `.env.example` with a long random `DB_PASSWORD`, `JWT_SECRET` (`openssl rand -base64 48`), `CORS_ALLOWED_ORIGINS` and `APP_BASE_URL` set to `https://ministry.christforallpeople.org`, and `DOMAIN=ministry.christforallpeople.org`.
- [ ] Start with HTTPS and virus scanning:
  `docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.production --profile scan --profile https up -d --build`
  The certificate is obtained and renewed automatically (Caddy). Check https://ministry.christforallpeople.org shows the padlock.
- [ ] Use a **fresh database** on the server: it starts with no demo people. (Do not copy the development database.)

## Accounts
- [ ] Sign in with the bootstrap administrator, then create the real System Administrator(s) under Users with real email addresses.
- [ ] Sign in as the new administrator, then disable `admin@example.org`, and remove `BOOTSTRAP_ADMIN_*` from `.env.production` and start again.
- [ ] On a copied or development database only: `./ops/disable-demo-accounts.sh <real-admin-email>` disables every `@demo.cfap.test` and `@example.org` account.

## Email (password reset and optional alert emails)
- [ ] **needs you** SMTP details from your email provider: host, port, user name, password and a sender address.
- [ ] Set `MAIL_ENABLED=true`, `MAIL_FROM` and `SMTP_*` in `.env.production`, restart, then use "Forgot your password?" with a real account to prove it arrives.

## Backups
- [ ] Schedule `./backups/backup.sh` daily (cron). It saves the database **and** the uploaded files (documents, portal photos, videos and files).
- [ ] Copy the files in `backups/` off the server regularly and encrypt them: they hold personal and financial data.
- [ ] Rehearse a restore once on the server: `RESTORE_DB=restore_check ./backups/restore.sh backups/<dump>.sql.gz` loads the dump into a throw-away database and leaves live data untouched. Compare a few table counts, then `DROP DATABASE restore_check`.
  (Rehearsed on the development stack on 2026-12-22: users, activities, portal posts, portal media and audit rows all matched.)

## After going live
- [ ] A native Kinyarwanda and Luganda speaker reviews the translations.
- [ ] Decide who may post to the portal (today: System Administrator and Pastors).
- [ ] Read `docs/SECURITY_REVIEW_CHECKLIST.md`; arrange an independent security test if the budget allows.
