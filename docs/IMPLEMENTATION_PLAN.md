# Implementation Checklist and Open Decisions

Legend: [x] done · [ ] outstanding

## Phase 1 – Initialization, architecture, database, branding
- [x] Architecture, ER diagram, API conventions (docs)
- [x] Spring Boot 4 / Java 21 backend skeleton, Maven wrapper
- [x] Liquibase schema: 27 specified tables + 12 supporting tables, constraints, indexes, seed data
- [x] Common API envelopes, global exception handler, deny-by-default security baseline, OpenAPI
- [x] Public branding endpoint reading the settings table
- [x] Angular 22 + Tailwind 4 app: shell (collapsible sidebar, header, footer), theming (light/dark), logo, a11y basics
- [x] Backend tests (8) and frontend tests (7) passing
- [x] Dockerfiles + Compose; verified running against PostgreSQL 16
- [x] Angular Material theme (dialogs, snackbar) - added in Phase 2
- [ ] Testcontainers-based PostgreSQL integration tests in CI (needs Docker in CI)

## Phase 2 - Authentication, users, authorization (complete)
- [x] Login / logout / refresh: 15-min JWT access token (kept in memory), rotating 7-day opaque refresh token in an HttpOnly, SameSite=Strict cookie, stored only as a SHA-256 hash
- [x] Refresh-token reuse detection (replay revokes the whole session family) and `X-CFAP-CSRF` header requirement on cookie endpoints
- [x] Rate limiting (per IP and per IP+account) and account lockout (5 failures, 15 min); identical errors for unknown vs wrong accounts
- [x] Forgot / reset (single-use, 30-min, hashed token; no user enumeration) / change password; password policy; bootstrap admin from environment
- [x] User CRUD, activate/deactivate (revokes sessions), role assignment, profile, login history; last-admin and self-lockout safeguards
- [x] Permission-based `@PreAuthorize` + forced-password-change filter; audit log for user/role/password/lockout events and `GET /audit-logs`
- [x] Angular: login, forgot/reset/change password, users admin (search, filters, pagination, dialogs), profile, audit log; auth interceptor with single-flight refresh + retry, route guards, permission-aware navigation
- [x] Backend 34 tests, frontend 26 tests; flow verified end-to-end on PostgreSQL via Docker
- [x] Ministry assignment - delivered in Phase 3 from the ministry page (members), not on user create/edit
- [ ] Deactivation takes effect on the access token at its expiry (max 15 min); sessions/refresh are revoked immediately
- [ ] Login rate limiter is in-memory (single instance); move to a shared store if the API is scaled out
- [ ] Playwright browser tests for the sign-in journey (Phase 10)

## Phase 3 – Ministries & membership (complete)
- [x] Ministry CRUD, categories, activate/deactivate (history kept), unique names (case-insensitive)
- [x] Leader assignment (user must hold the Ministry Leader role; previous leader becomes a member)
- [x] Membership with history (`left_on`, never deleted); roles Member/Coordinator; leader cannot be removed
- [x] Row-level access: non-"view all" users only see ministries they lead or belong to (404 otherwise)
- [x] Contact details (email, phone) visible only to those who can manage members
- [x] Ministries list + detail UI, member management dialogs; backend and UI tests
- [ ] Ministry activity history, objectives and performance views - arrive with Phases 4-5
## Phase 4 – Activity planning, approvals, scheduling, execution, calendar (complete)
- [x] Plan activities (drafts, plan level, schedule, budget estimate, resources); only the ministry leader plans
- [x] Workflow DRAFT → SUBMITTED → APPROVED → IN_PROGRESS ⇄ DELAYED → COMPLETED, CANCELLED from any open state (reason required)
- [x] Approval by `ACTIVITY_APPROVE`: approve / reject / request changes; rejected work returns to DRAFT with the reviewer's comments; every decision is kept
- [x] Assignments (coordinator / volunteer / participant, active ministry members only; removal keeps history), tasks, progress updates, challenges, delay explanations, schedule/budget change requests
- [x] Append-only activity history; audit log entries for every step
- [x] Visibility rules, month calendar, schedule-conflict detection (same location or same owner)
- [x] Backend 8 tests, frontend specs for API client, detail permissions and prompt dialog
- [ ] Approval policies (`approval_policies`, e.g. skip church approval below a budget) – every activity currently requires approval (decision 1 below)
- [ ] Activity documents / evidence uploads – schema exists; arrives with reports (Phase 5)
- [ ] Linking activities to objectives – arrives with Phase 5
- [ ] Notifications on submit/decision – Phase 9
## Phase 5 – Activity reports, objectives & KPIs
## Phase 6 – Budgets & expenditure
## Phase 7 – Attendance & participation
## Phase 8 – Spiritual development & outreach impact
## Phase 9 – Dashboards, analytics, notifications, exports (PDF/Excel/CSV)
## Phase 10 – E2E (Playwright), security testing, production deployment, full documentation set

## Open business decisions (assumptions to confirm)
1. **Approval policy**: which activities need church-level approval? Assumption: all, with a configurable per-ministry
   rule (`approval_policies`, e.g. only above a budget threshold).
2. **Who approves budgets?** Assumption: Pastor approves; Ministry Leader requests. Is there a separate treasurer role?
3. **Multiple roles per user / multiple ministries per leader?** Schema allows both; UI assumes one primary ministry.
4. **Member self-registration?** Spec says admin-created accounts only; assumed no public sign-up.
5. **Schedule conflicts**: block or warn? Assumption: warn on same location/coordinator overlap, block on same
   coordinator double-booking for approved activities.
6. **Attendance privacy**: may Ministry Leaders see named attendance of their own ministry only? Assumed yes.
7. **Object storage provider** (S3-compatible, Azure Blob, …) and **email provider** for production.
8. **Hosting target and domain** for HTTPS (cloud provider not specified).
9. **Retention**: how long to keep login history/audit logs and documents?
10. **Language/locale**: English only initially? (Kinyarwanda/French would need i18n from the start.)
11. **Currency display**: RWF has no minor unit in practice; amounts are stored with 2 decimals – confirm rounding.
