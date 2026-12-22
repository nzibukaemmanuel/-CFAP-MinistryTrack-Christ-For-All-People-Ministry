# Testing

| Layer | Tool | Command | Scope |
|---|---|---|---|
| Backend | JUnit 5, MockMvc, H2 (PostgreSQL mode) | `cd backend && ./mvnw verify` | every module's API, role matrix, validation, audit, exports, `SecurityHardeningTest` |
| Frontend | Vitest + Angular testing | `cd frontend && CI=1 npx ng test --watch=false` | components, services, guards, capability-based UI |
| End to end | Playwright (Chromium) | see below | real browser against the running Docker stack |

## End-to-end tests
```
docker compose up -d --build
cd e2e && npm ci && npx playwright install chromium
E2E_ADMIN_EMAIL=<admin> E2E_ADMIN_PASSWORD=<password> npx playwright test
```
The admin credentials are read from the environment only and are used solely to create throw-away users (pastor, leader,
coordinator, member) through the API. Tests do not touch existing data. Specs: sign-in journey, admin access boundary,
pastor dashboard, the full approval workflow with notifications, charts rendering under the strict CSP, CSV export.

Sign-ins are rate limited, so one scenario is shared between spec files (cached in `e2e/.scenario.json`, deleted at the
start of each run). If you re-run repeatedly and see `RATE_LIMITED`, wait a minute.

## Results at the end of Phase 10
Backend 91 tests, frontend 91 tests, Playwright 10 tests: all passing.
