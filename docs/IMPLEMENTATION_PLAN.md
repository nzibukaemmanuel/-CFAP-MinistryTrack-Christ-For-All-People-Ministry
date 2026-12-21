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
- [x] Playwright browser tests for the sign-in journey (Phase 10)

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
- [ ] Activity documents / evidence uploads – schema exists; needs file storage (Phase 9 hardening)
- [x] Linking activities to objectives – delivered in Phase 5
- [ ] Notifications on submit/decision – Phase 9
## Phase 5 – Activity reports, objectives & KPIs (complete)
- [x] Church-wide objectives (`OBJECTIVE_CHURCH_MANAGE`) and ministry objectives (leader of that ministry) that can support a church objective; draft → active → achieved → closed (closed is final)
- [x] Indicators (count, percentage, amount, milestone, qualitative) with baseline/target, lower-is-better support, deactivate-never-delete
- [x] Append-only measurements; a correction is a new reading that supersedes the old one, which stays in the history
- [x] Progress is computed, never invented: no measurement means no figure; numeric progress = (actual − baseline) / (target − baseline) capped 0–100; qualitative: not met 0, partially 50, met/exceeded 100; objective progress = average of active indicators that have data
- [x] Activities link to church objectives or their own ministry's objectives
- [x] Activity reports: written by an assigned coordinator after completion; review chain DRAFT → SUBMITTED → (ministry leader) UNDER_REVIEW → (church reviewer) APPROVED, returnable for revision at either step with required comments; no self-review
- [x] Approved reports are immutable; a correction is a new version (v2, v3 …) and earlier versions remain readable
- [x] Ministry performance summary (activities by status, completion rate, reports by status, objective progress, recently completed) for the leader and church leadership
- [x] Backend 67 tests in total (6 objectives, 6 reports/performance), frontend 56 tests
- [ ] Report attachments and photos (schema exists, needs file storage) – Phase 9 hardening or a later slice
- [ ] Report and objective export (PDF/Excel/CSV) – Phase 9
- [ ] Notifications on report submit/review – Phase 9
- [ ] Configurable review chain (e.g. skip church review below a threshold) – every report currently takes both reviews (decision 2 below)
## Phase 6 – Budgets & expenditure (complete)
- [x] Budget request per activity: leader (`BUDGET_REQUEST`) drafts, edits and submits; Pastor (`BUDGET_APPROVE`) approves (optionally a different amount) or rejects with required comments; a decided budget is never edited and a rejected one is followed by a new request (history kept)
- [x] One open or approved budget per activity (409 `BUDGET_EXISTS`); requests are refused for completed or cancelled activities
- [x] Spending is recorded only by the coordinator assigned to the activity (`EXPENDITURE_RECORD`), only against an approved budget, with category, date (not in future), description, optional payment reference
- [x] Overspend rule: spending beyond the approved amount needs a written explanation (422 `OVERSPEND_EXPLANATION_REQUIRED`); the entry is audited as an overspend
- [x] Nothing deleted: a mistaken expenditure is voided with a reason (by its recorder or a budget approver) and drops out of the totals
- [x] Budget vs spent vs remaining per activity and per ministry; all money is `BigDecimal`; currency comes from the `finance.currency` setting
- [x] Finance visibility: `FINANCE_VIEW` holders (Pastor church-wide, leader own ministry) and the assigned coordinator. **The System Administrator has no finance access** (403 `ACCESS_DENIED`)
- [x] Audited: budget created/updated/submitted/approved/rejected, expenditure recorded/overspend/voided
- [x] UI: budget and spending panel on the activity page, budget vs spent on the ministry page, "Budgets" approval queue for the Pastor
- [x] Backend 70 tests (3 finance), frontend 64 tests
- [ ] Receipt upload (schema has `receipt_key`/`receipt_name`; needs file storage)
- [ ] Separate treasurer role / second approver above a threshold (decision 2 below)
- [ ] Finance export (PDF/Excel/CSV) and budget notifications – Phase 9
## Phase 7 – Attendance & participation (complete)
- [x] Attendance sessions per activity, recorded by the assigned coordinator (`ATTENDANCE_RECORD`) once the activity is running or completed: date, optional title, head count, visitors, first-timers, volunteers, notes
- [x] Counts are validated: a head count or a named list is required, visitors/first-timers/volunteers cannot exceed the total, named present cannot exceed the head count, no future dates
- [x] Optional named attendance (members by account, visitors by name). **Named attendance is readable only with `ATTENDANCE_VIEW_INDIVIDUAL`** (Pastor; leader for own ministry); each read is audited. The Administrator and the recording coordinator see aggregates only
- [x] Nothing deleted: a mistaken session is voided with a reason (recorder or ministry leader) and excluded from statistics (migration `010-attendance-voiding.sql`)
- [x] Interest registration (approved/running activities) and anonymous feedback (1-5 + comment) once an activity is completed, by ministry members or assignees; statistics only for leader, church-wide viewers and the coordinator
- [x] Ministry participation: sessions, average attendance, first-timers, monthly trend, average rating, and member session counts for individual-data viewers
- [x] UI: attendance and interest/feedback panels on the activity page, participation card on the ministry page
- [x] Backend 73 tests (3 attendance), frontend 74 tests
- [ ] Attendance export and notifications – Phase 9
- [ ] Per-member participation rate over time and low-participation alerts – Phase 9 analytics
## Phase 8 – Spiritual development & outreach impact (complete)
- [x] Aggregate indicators only, from a controlled vocabulary (e.g. people reached, decisions for Christ, follow-ups, baptisms, Bible study participants, discipleship groups). **No per-person spiritual scores or pastoral-care notes exist by design**; the UI tells users not to enter names
- [x] Submitted by the ministry's own leader (`OUTREACH_SUBMIT`) for a closed period (end not in the future); a quantity, a narrative, or both; optional link to an activity of the same ministry
- [x] Visibility: the ministry's leader and church leadership (`ANALYTICS_CHURCH`). **The System Administrator, members and other ministries' leaders have no access**
- [x] Confidential narratives are shown only to their author and church leadership; a successor leader sees only that one exists
- [x] Nothing deleted: a mistaken record is voided with a reason (author or church leadership) and excluded from totals (migration `011-outreach-voiding.sql`)
- [x] Ministry impact summary and church-wide summary (totals per indicator, per ministry), optional date range
- [x] UI: impact panel with record/void on the ministry page for the leader, church-wide "Outreach" page for church leadership
- [x] Fixed a schema defect found by the tests: `record_type VARCHAR(20)` could not hold `SPIRITUAL_DEVELOPMENT` (21 chars); widened in the same migration
- [x] Backend 76 tests (3 outreach), frontend 78 tests
- [ ] Trend charts over time and objective-linked impact – Phase 9 dashboards
- [ ] Export of impact reports – Phase 9
## Phase 9 – Dashboards, analytics, notifications, exports (PDF/Excel/CSV) (complete)
- [x] Notifications: in-app, created in the same transaction as the event (so none exist for rolled-back changes), de-duplicated per (user, event), never sent to the person who caused the event. Events: activity submitted (approvers) and decided (creator); report submitted (ministry leader), forwarded (church reviewers) and reviewed (author); budget submitted (approvers) and decided (requester). Each user reads and changes only their own; header bell with unread count, notifications page, mark read / read all
- [x] Dashboard: scope-aware figures computed from stored records. CHURCH (`ANALYTICS_CHURCH`), MINISTRY (`ANALYTICS_MINISTRY`, ministries the user leads) or PERSONAL (own assigned upcoming activities). Activities by status, upcoming, pending queues (shown only with the permission to act on them), finance totals (only with `FINANCE_VIEW`), six-month attendance trend. **The System Administrator sees only system figures (active users), no activity analytics and no finance**
- [x] Charts: ECharts loaded on demand (own chunk), SVG, with `aria-label` and a screen-reader list of the same data
- [x] Exports: activities, finance, attendance by month, outreach as CSV, Excel (.xlsx) or PDF (`EXPORT_DATA`: Pastor, ministry leaders). Built from the same services as the screens, so scope and privacy rules cannot be bypassed (a leader cannot export another ministry; the Administrator cannot export at all); every export is audited as `DATA_EXPORTED`
- [x] Spreadsheet formula injection guarded: cells beginning with `= + - @` are prefixed so they stay text
- [x] Backend 82 tests, frontend 88 tests
- [ ] E-mail delivery of notifications (needs SMTP settings; `emailed_at` column is reserved) and notification preferences
- [ ] Scheduled/automatic reminders (e.g. activities starting soon, overdue reports)
- [ ] Report attachments, activity documents and receipt upload (need file storage)
- [ ] Exports of reports and objectives, and per-member attendance export (individual data needs its own audited, permission-checked path)
## Phase 10 – E2E (Playwright), security testing, production deployment, full documentation set
- [x] Playwright suite in `e2e/` (9 tests): sign-in journey, admin access boundary, pastor dashboard, approval workflow with notifications, charts under CSP, CSV export
- [x] E2E found and fixed two real defects: Beasties critical-CSS inlining and the inline theme script were blocked by the strict CSP, leaving pages unstyled
- [x] `SecurityHardeningTest`: every `/api/` endpoint returns 401 anonymously, CORS refusal, no stack traces; `npm audit` clean
- [x] `docker-compose.prod.yml` (no published DB/API ports, required secrets, healthchecks, limits), `backups/backup.sh` and `restore.sh`
- [x] GitHub Actions CI (backend tests, frontend tests/build/audit, Playwright against the compose stack)
- [x] Docs: DEPLOYMENT, SECURITY, TESTING, USER_GUIDE
- [x] Post-plan additions: official logo and brand colours, immediate lock-out of deactivated accounts, reports/objectives export, daily reminders, activity documents (see docs/WORK_LOG.md)
- [ ] Not done: independent penetration test, restore rehearsal on live data, TLS proxy configuration (documented only), shared rate limiter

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
