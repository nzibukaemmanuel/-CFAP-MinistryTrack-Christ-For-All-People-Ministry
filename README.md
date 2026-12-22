# CFAP MinistryTrack

<p align="center"><img src="docs/assets/logo.png" alt="Christ For All People seal" width="140"></p>

Ministry management and activity monitoring platform for **Christ For All People Ministry (CFAP)**.
Plan, coordinate, monitor, evaluate and report ministry activities, objectives, budgets, attendance and outreach.

> **Status: Phases 1-10 of 10 complete** (foundation, authentication, user management, ministries and membership, activity planning and approvals, reports, objectives and KPIs, budgets and expenditure, attendance and participation, outreach and spiritual development, dashboards, notifications and exports, end-to-end tests, production deployment). See [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md)
> for what exists and what is outstanding. Activities and the other business modules arrive in the following phases.

| Folder | Contents |
|---|---|
| `backend/` | Spring Boot 4 · Java 21 · PostgreSQL · Liquibase |
| `frontend/` | Angular 22 · Tailwind CSS 4 · ECharts |
| `docs/` | Architecture, database design, implementation plan |

## Run with Docker (recommended)
Requires Docker Desktop / Engine.

PowerShell:
```powershell
Copy-Item .env.example .env       # then edit DB_PASSWORD
docker compose up -d --build
```
Linux/macOS:
```bash
cp .env.example .env && nano .env
docker compose up -d --build
```
Open http://localhost:18081 · API docs http://localhost:18080/swagger-ui.html · health http://localhost:18081/actuator/health

Default host ports are 18081 (web), 18080 (API), 15432 (Postgres); change them in `.env`.
Stop: `docker compose down` (add `-v` to also delete the database volume).

## Develop locally
Backend (needs a PostgreSQL database; env vars `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`):
```powershell
cd backend; .\mvnw spring-boot:run          # Linux/macOS: ./mvnw spring-boot:run
.\mvnw test                                  # tests use in-memory H2 (PostgreSQL mode)
```
Frontend (proxies `/api` to http://localhost:8080):
```powershell
cd frontend; npm ci; npm start               # http://localhost:4200
npm test -- --watch=false
```

## Configuration
Everything secret or environment-specific comes from environment variables; see `.env.example`.
Profiles: `dev` (default) and `prod` (no defaults, Swagger disabled, secure cookies).

## Documentation
[Implementation plan](docs/IMPLEMENTATION_PLAN.md) | [Architecture](docs/SYSTEM_ARCHITECTURE.md) | [Database](docs/DATABASE_DESIGN.md) | [API](docs/API_DOCUMENTATION.md) | [Deployment](docs/DEPLOYMENT.md) | [Go-live checklist](docs/GO_LIVE_CHECKLIST.md) | [Security](docs/SECURITY.md) | [Testing](docs/TESTING.md) | [User guide](docs/USER_GUIDE.md)

## Security notes
No credentials are committed. `.env` is git-ignored. Production must run behind HTTPS (terminate TLS at a reverse
proxy/load balancer and forward `X-Forwarded-Proto`).

## First sign-in
Set `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` in `.env` before the first start (only used while no users
exist). Sign in at http://localhost:18081, you will be asked to choose a new password. Then create other users under
**Users**; each gets a one-time temporary password to hand over securely. Remove the bootstrap variables afterwards.

In development with email disabled, password-reset links are written to the backend log
(`docker compose logs backend`). In production configure SMTP (`MAIL_ENABLED=true`, `SMTP_*`).
