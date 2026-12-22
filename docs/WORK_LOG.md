# Work log (autonomous session after Phase 10)

Everything below is committed locally in small commits under the project owner's git identity. Everything up to `2647393` is pushed. Run `git log --oneline c1ee91f..HEAD` to see each change.

## What changed, in order
1. **Phase 10 fixes found by the E2E suite**
   - Critical-CSS inlining was blocked by the strict CSP and left pages unstyled -> disabled in `frontend/angular.json` (production).
   - The inline dark-mode script was blocked -> moved to `frontend/public/theme-init.js`.
2. **Phase 10 deliverables**: Playwright suite (`e2e/`), `SecurityHardeningTest`, `docker-compose.prod.yml`, `backups/backup.sh|restore.sh`,
   `.github/workflows/ci.yml`, docs (`DEPLOYMENT`, `SECURITY`, `TESTING`, `USER_GUIDE`).
3. **Brand**: the supplied seal (`Downloads/CFAP Logo.jpeg`) was cropped to a transparent circle and is used as the app logo
   (`frontend/public/logo.png`, `app-logo`), favicon and touch icon, and in the README. Default colours became navy `#1D3461` and gold `#B8892F`
   (taken from the seal); migration `012-brand-colours` updates them only where the administrator never changed the old defaults.
4. **Security**: `ActiveAccountFilter` - a deactivated user's existing access token is refused on the next request (was valid up to 15 min).
5. **Exports**: `reports` and `objectives` datasets, with buttons on the Reports and Objectives lists. Same permission gate as the others.
6. **Reminders**: `ReminderService` (daily 07:00 UTC, `cfap.reminders.cron`): activity starting within 48 h, and report overdue 3 days after the
   activity ended. In-app notifications, de-duplicated per day.
7. **Activity documents**: upload/list/download/remove-with-reason (`documents` package, migration `013-document-removal`), local disk volume `uploads`,
   UI panel on the activity page, backend + frontend + E2E tests.

8. **Expenditure receipts**: one receipt per expenditure, attached by the recorder, viewable by finance viewers only (never the administrator), downloads are audited. Backend + UI + tests.
9. **Report attachments**: photos/files on a report, added or removed (with reason) by the author while the report is editable; reviewers view and download. Migration `014`. The documents panel is now reusable (`basePath`).
10. **Notification emails**: optional email copy of each in-app notification (title and link only, sent after commit, failures never affect the workflow), per-user opt-out on the Notifications page (migration `015`). Dormant until `MAIL_ENABLED=true` and `SMTP_*` are set. Tested with a mocked mail sender only; not tried against a real SMTP server.

11. **Decisions answered** (2026-12-22): one church made of **departments** (UI wording renamed; code/API keep "ministry"); the System Administrator now holds every permission (migration `016`, 10 tests rewritten); role names migration `017`.
12. **Virus scanning**: ClamAV (`clamd` INSTREAM), optional, fail-closed, profile `scan`.
13. **Feedback**: general feedback page for everyone (optional anonymity) and a review inbox for `FEEDBACK_VIEW` (administrator, pastor); migration `018`.
14. **Languages**: English, Kinyarwanda, French, Kiswahili, Luganda with a header switcher (`core/i18n`). English text is the key; untranslated or dynamic text stays English. **Kinyarwanda and Luganda are machine-drafted and need review by a native speaker before go-live.**
15. Domain `ministry.christforallpeople.org` set in the deployment docs; `docs/SECURITY_REVIEW_CHECKLIST.md` added.

## Decisions I made (change them if you disagree)
- Brand colours were derived from the seal, not supplied by you. The administrator can still override them in settings.
- Reminder timing (48 h before, 3 days after) is a guess; the 11 open business decisions in the plan are still unanswered.
- Documents may be added by the ministry leader or an assigned coordinator, removed by the uploader or leader, visible to anyone who can see the activity.
- Allowed upload types: PDF, PNG, JPG, DOCX, XLSX, PPTX, TXT, max 10 MB.

## Not done / next candidates
- Virus scanning of uploads, shared rate limiter (Redis), independent penetration test, restore rehearsal.
- Pushed to GitHub (c1ee91f..2647393) after you said "next". The first attempts failed with a connection reset; a retry later succeeded.

## Verification at the end of this session
Backend 97 tests, frontend 96 tests, Playwright 10 tests (rebuilt Docker stack, after the admin-full-access, departments, scanning, feedback and language changes).

## Members portal (2026-12-22)
- Public portal at / (events, news, gallery and live, stories, departments) beside the staff app at /login; staff page /portal-admin (PORTAL_MANAGE: System Administrator, Pastor).
- Posts carry photos, video and audio, uploaded or recorded in the browser (MediaRecorder); live = embedded YouTube/Vimeo/Facebook link, not self-hosted streaming.
- Migration 019; nginx CSP, Permissions-Policy and upload limits updated.
- Not done: leaders proposing highlights; Kinyarwanda/Luganda portal text needs native review.
- Verification: backend 101, frontend 105, Playwright 11 (rebuilt Docker stack).

## Live notifications and event posting (2026-12-22)
- Server-sent-events stream for notifications; header opens it while signed in. Department members are notified when an activity is approved; everyone when an event, announcement or live post is published.
- Posted events (date, place) with photos, videos, audio and files; public events page and home show them.
- Migration 020. Limits: live push is in memory (single backend instance); visitors who are not signed in are not pushed anything; no browser push or SMS.
- Go-live pass (2026-12-22): backups now include uploaded files; restore rehearsed into a scratch database (counts matched); optional Caddy HTTPS profile; demo-account disable script; docs/GO_LIVE_CHECKLIST.md.

## Leader-proposed portal posts (2026-12-22)
- Migration 021: PENDING status, review note, PORTAL_PROPOSE permission for leaders. Flow: draft, send for review, publish or send back with reason; authors are notified. Leaders cannot post live broadcasts or touch other departments.

## Membership self-service (2026-12-22)
- Migration 022 and /membership page: browse departments, request to join, withdraw; leaders approve or decline with a reason; notifications both ways. Not done yet: RSVP to events, a member profile of their own attendance.
- My participation on the profile page (GET /api/v1/membership/me). RSVP was not rebuilt: "I'm interested" on an activity already does that.

## Photo optimisation (2026-12-22)
- Portal PNG/JPEG uploads are resized (max 1600 px), rotated upright and stripped of metadata (GPS) on upload. WEBP and GIF unchanged.
- 2026-12-22: Portal search and archive (public /search page, GET /api/v1/public/portal/search); CI fixed (mvnw executable bit); approval and email settings now change behaviour.
- 2026-12-22: Two-step sign-in (authenticator app, recovery codes, admin reset, optional require-for-everyone).
- 2026-12-22: Dashboard: needs-your-attention panel, account security and portal figures, month-on-month comparisons, department activity, clearer layout.

## Members portal engagement (2026-12-22)
Built: event sign-up ("I'm coming") with 30-day contact purge, prayer requests (staff page, dashboard item, notification without the text), member registration with administrator approval, sermon archive (series and speaker), a better home page (live first, ticking countdown, Visit us block from Settings), and a shared quick-check/honeypot/rate-limit guard for the public forms. Migration `024-member-engagement.sql`. Verified: 130 backend tests, 130 frontend tests, 21 Playwright tests against the rebuilt Docker stack, migration applied on PostgreSQL.
Not built on purpose: visitor email or browser push (no mail server yet), online giving (needs a payment provider), comments and reactions.
Next: the staff-portal list (scheduled backups, pastoral care, reminders, bulk import and messaging, mobile attendance, audit export).

## Scheduled backups (2026-12-22)
`ops/install-backup-schedule.sh` installs the nightly cron job and `ops/check-backup.sh` reports a missing or stale backup. Tested the check here (fresh passes, stale fails). The cron install itself needs the Linux server: it was not run on this Windows machine. Copying backups off the host is still manual.

## Pastoral care (2026-12-22)
New module: care items with owner, due date, append-only notes, close/reopen, overview attention items. Migration 025, permission CARE_MANAGE (Administrator, Pastor). Also fixed a real race in the portal admin page (a slow older tab response could replace a newer one), found as a flaky e2e. 131 backend, 131 frontend, 22 e2e tests. Not yet: automatic overdue reminders (next item).

## Reminders (2026-12-22)
The daily 07:00 reminder job now also nudges: assignees of overdue tasks (daily), approvers of activities and budgets waiting over 3 days (weekly), and owners of overdue care items (daily, without naming the person). Each is keyed so it is sent once per period. Tested: stale approvals and care reminders; the overdue-task query runs but has no dedicated test.
