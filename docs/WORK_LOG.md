# Work log (autonomous session after Phase 10)

Everything below is committed locally in small commits under the project owner's git identity. Nothing after the Phase 9 push
(`c1ee91f`) has been pushed yet. Run `git log --oneline c1ee91f..HEAD` to see each change.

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

## Decisions I made (change them if you disagree)
- Brand colours were derived from the seal, not supplied by you. The administrator can still override them in settings.
- Reminder timing (48 h before, 3 days after) is a guess; the 11 open business decisions in the plan are still unanswered.
- Documents may be added by the ministry leader or an assigned coordinator, removed by the uploader or leader, visible to anyone who can see the activity.
- Allowed upload types: PDF, PNG, JPG, DOCX, XLSX, PPTX, TXT, max 10 MB.

## Not done / next candidates
- Report attachments (storage layer is ready; table `report_attachments` exists).
- Email delivery of notifications and per-user preferences (MailService exists for password reset only).
- Virus scanning of uploads, shared rate limiter (Redis), independent penetration test, restore rehearsal.
- Push to GitHub: you approved ("next"), but GitHub was unreachable from this machine (connection reset on every attempt). Run `git push origin main` when the network allows.

## Verification at the end of this session
Backend 90 tests, frontend 91 tests, Playwright 10 tests (against the rebuilt Docker stack).
