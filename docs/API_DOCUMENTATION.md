# CFAP MinistryTrack - API Documentation

Interactive docs: `/swagger-ui.html` (dev profile). Conventions are in [SYSTEM_ARCHITECTURE.md](SYSTEM_ARCHITECTURE.md#5-api-conventions).
Authenticated calls send `Authorization: Bearer <accessToken>`.

## Authentication (`/api/v1/auth`)
| Method & path | Auth | Notes |
|---|---|---|
| POST `/login` | public | `{email,password}` → `{accessToken,tokenType,expiresInSeconds,user}`; sets `cfap_rt` refresh cookie. 401 `INVALID_CREDENTIALS`, 423 `ACCOUNT_LOCKED`, 403 `ACCOUNT_DISABLED`, 429 `RATE_LIMITED` |
| POST `/refresh` | cookie + `X-CFAP-CSRF: 1` | Rotates the cookie, returns a new access token. 401 `INVALID_REFRESH_TOKEN`; 403 `CSRF_HEADER_MISSING` |
| POST `/logout` | cookie + `X-CFAP-CSRF: 1` | Revokes the session family, clears the cookie (204) |
| POST `/forgot-password` | public | Always 202 with the same message |
| POST `/reset-password` | public | `{token,newPassword}`; 400 `INVALID_RESET_TOKEN` / `WEAK_PASSWORD`; revokes all sessions |
| POST `/change-password` | bearer | `{currentPassword,newPassword}`; returns a fresh session; 400 `INVALID_CURRENT_PASSWORD` / `PASSWORD_REUSED` |
| GET/PUT `/me` | bearer | Own profile (name, phone) |
| GET `/me/login-history` | bearer | Paged own sign-in events |

While `mustChangePassword` is true, every other endpoint returns 403 `PASSWORD_CHANGE_REQUIRED`.
Password policy: 10-128 chars with upper-case, lower-case and a digit.

## Users (`/api/v1/users`) - permission `USER_MANAGE`
| Method & path | Extra permission | Notes |
|---|---|---|
| GET `/` | | `q`, `enabled`, `role`, `page`, `size`, `sort` (`lastName|firstName|email|createdAt|lastLoginAt`) |
| POST `/` | `ROLE_MANAGE` | `{email,firstName,lastName,phone?,roles[]}` → 201 `{user,temporaryPassword}` (shown once). 409 `EMAIL_IN_USE`, 400 `UNKNOWN_ROLE` |
| GET/PUT `/{id}` | | Profile fields |
| PATCH `/{id}/status` | | `{enabled}`; 422 `CANNOT_DEACTIVATE_SELF`, `LAST_ADMIN` |
| PUT `/{id}/roles` | `ROLE_MANAGE` | `{roles[]}`; 422 `CANNOT_REMOVE_OWN_ADMIN`, `LAST_ADMIN` |
| GET `/{id}/login-history` | | Paged |

## Ministries (`/api/v1/ministries`)
Any authenticated user; results are scoped to ministries the caller leads or belongs to unless they hold `MINISTRY_VIEW_ALL`. Inaccessible ministries return 404.

| Method | Path | Notes |
|---|---|---|
| GET | `/ministries?q&status&categoryId&page&size` | Paged list |
| POST | `/ministries` | `MINISTRY_MANAGE`; optional `leaderId` |
| GET / PUT | `/ministries/{id}` | PUT needs `MINISTRY_MANAGE` |
| PATCH | `/ministries/{id}/profile` | Leader or manager: description and purpose only |
| PATCH | `/ministries/{id}/status` | `MINISTRY_MANAGE`: `{active}` |
| PUT | `/ministries/{id}/leader` | `MINISTRY_MANAGE`; 422 `LEADER_ROLE_REQUIRED` |
| GET | `/ministries/leader-candidates?q` | `MINISTRY_MANAGE` |
| GET / POST | `/ministries/{id}/members` | `includeFormer` honoured for managers only; 422 `MINISTRY_INACTIVE` |
| PATCH / DELETE | `/ministries/{id}/members/{userId}` | DELETE sets `left_on`; 422 `CANNOT_REMOVE_LEADER`, `USE_LEADER_ASSIGNMENT` |
| GET | `/ministries/{id}/member-candidates?q` | Users not currently in the ministry |
| GET / POST / PUT | `/ministry-categories` | Writes need `SETTINGS_MANAGE` |

Duplicate names return 409 `MINISTRY_NAME_IN_USE`. Responses carry `canManage` / `canManageMembers` hints for the UI; the server re-checks every action.

## Activities (`/api/v1/activities`)
Visibility: the ministry leader and creator see everything about their activities (including drafts); church-wide viewers (Pastor, Administrator) see everything except other people's drafts; members and assignees see approved work only. Anything else is 404. Responses carry a `can` object (edit, submit, decide, start, ...) for the UI; the server re-checks every action.

| Method | Path | Notes |
|---|---|---|
| GET | `/activity-categories` | |
| GET | `/activities?q&ministryId&status&from&to&mine&page&size` | Paged, visibility-scoped |
| GET | `/activities/calendar?from&to&ministryId` | Up to 500 events, range ≤ 400 days |
| POST | `/activities` | `ACTIVITY_PLAN` and leader of the ministry; ministry must be active |
| GET / PUT | `/activities/{id}` | PUT: leader, drafts only (422 `NOT_EDITABLE`) |
| POST | `/activities/{id}/transitions` | `{action: SUBMIT\|START\|DELAY\|RESUME\|COMPLETE\|CANCEL, reason}` |
| POST | `/activities/{id}/decision` | `ACTIVITY_APPROVE`: `{decision: APPROVED\|REJECTED\|REVISION_REQUESTED, comments}` |
| POST | `/activities/{id}/progress` | Executor: `PROGRESS_UPDATE` (percent, never decreasing), `CHALLENGE`, `DELAY_EXPLANATION`, `SCHEDULE_CHANGE_REQUEST`, `BUDGET_CHANGE_REQUEST` |
| POST / DELETE | `/activities/{id}/assignments[/{assignmentId}]` | Leader; assignee must be an active ministry member |
| POST / PATCH | `/activities/{id}/tasks[/{taskId}]` | Executor; assignees may change the status of their own task |

Executor = ministry leader, or an assigned coordinator holding `ACTIVITY_EXECUTE`. Errors: 422 `ILLEGAL_TRANSITION`, `REASON_REQUIRED`, `COMMENTS_REQUIRED`, `START_IN_PAST`, `INVALID_SCHEDULE`, `SELF_APPROVAL`, `NOT_A_MEMBER`, `ACTIVITY_CLOSED`, `PROGRESS_REGRESSION`; 409 `ALREADY_ASSIGNED`. Detail responses include `conflicts` (overlapping live activities at the same location or with the same owner that the caller may see).

## Objectives & KPIs (`/api/v1/objectives`)
Church objectives are readable by everyone signed in; ministry objectives follow ministry visibility (404 otherwise). Managing needs `OBJECTIVE_CHURCH_MANAGE` (church) or `OBJECTIVE_MINISTRY_MANAGE` and leadership of the ministry. Detail responses carry `canManage`.

| Method | Path | Notes |
|---|---|---|
| GET | `/objectives?q&scope&ministryId&status&page&size` | Paged; summaries include computed `progressPercent` (absent when nothing is measured) |
| POST | `/objectives` | `{scope, ministryId, parentId, title, startDate, endDate, ...}`; a ministry objective may support a church objective |
| GET / PUT | `/objectives/{id}` | PUT cannot change scope/ministry (422 `SCOPE_FIXED`) |
| PATCH | `/objectives/{id}/status` | DRAFT→ACTIVE→ACHIEVED/CLOSED; CLOSED is final (422 `OBJECTIVE_CLOSED`) |
| POST / PUT | `/objectives/{id}/indicators[/{indicatorId}]` | Numeric types need a target on the correct side of the baseline (422 `TARGET_REQUIRED`, `INVALID_TARGET`); `active:false` retires an indicator |
| POST | `/objectives/{id}/indicators/{indicatorId}/measurements` | `{measuredOn, value \| rating, notes, activityId, supersedesId}`; corrections supersede (409 `ALREADY_CORRECTED`) |
| PUT | `/activities/{id}/objectives` | Leader: `{objectiveIds}`; church objectives or the ministry's own, active only |

## Reports (`/api/v1`)
Reports are internal: the author sees their own (including drafts); the ministry leader and church reviewers (`REPORT_CHURCH_VIEW`) see submitted reports; members and administrators see none (404).

| Method | Path | Notes |
|---|---|---|
| GET | `/reports?status&ministryId&activityId&needsMyReview&page&size` | `needsMyReview` = the caller's review queue |
| GET | `/activities/{id}/reports` | Versions visible to the caller |
| POST | `/activities/{id}/reports` | `REPORT_SUBMIT` and an assigned coordinator; activity must be COMPLETED (422 `ACTIVITY_NOT_COMPLETED`); creates v1, or a correction after an approved version (409 `REPORT_IN_PROGRESS`) |
| GET / PUT | `/reports/{id}` | PUT: author only, DRAFT or RETURNED_FOR_REVISION (422 `REPORT_LOCKED`) |
| POST | `/reports/{id}/submit` | 422 `REPORT_INCOMPLETE` lists what is missing |
| POST | `/reports/{id}/review` | `REPORT_REVIEW`: `{decision, comments}`. SUBMITTED: ministry leader → `UNDER_REVIEW` or `RETURNED_FOR_REVISION`. UNDER_REVIEW: church reviewer → `APPROVED` or `RETURNED_FOR_REVISION`. 422 `COMMENTS_REQUIRED`, `SELF_REVIEW`, `INVALID_DECISION` |

## Finance (`/api/v1`)
Visible to `FINANCE_VIEW` holders (Pastor church-wide, leader for own ministry) and the activity's assigned coordinator. The System Administrator gets 403 `ACCESS_DENIED`. Amounts are decimal numbers; `currency` comes from the `finance.currency` setting.

| Method | Path | Notes |
|---|---|---|
| GET | `/expense-categories` | any authenticated user |
| GET | `/budgets?status=` | `BUDGET_APPROVE`; paged approval queue / list |
| GET | `/activities/{id}/finance` | budgets, approved / spent / remaining, `overspent`, expenditures (voided ones included, flagged), capability flags |
| GET | `/ministries/{id}/finance` | `FINANCE_VIEW` and (leader of the ministry or church-wide); approved vs spent per activity |
| POST | `/activities/{id}/budgets` | `BUDGET_REQUEST` + ministry leader: `{requestedAmount, justification}`. 409 `BUDGET_EXISTS`, 422 `ACTIVITY_CLOSED` |
| PUT | `/budgets/{id}` | draft only; 422 `BUDGET_LOCKED` |
| POST | `/budgets/{id}/submit` | DRAFT → SUBMITTED |
| POST | `/budgets/{id}/decision` | `BUDGET_APPROVE`: `{outcome: APPROVE\|REJECT, approvedAmount?, comments?}`. 422 `NOT_SUBMITTED`, `COMMENTS_REQUIRED` (reject), 403 `SELF_APPROVAL` |
| POST | `/activities/{id}/expenditures` | `EXPENDITURE_RECORD` + assigned coordinator: `{categoryId, amount>0, spentOn, description, paymentReference?, overspendExplanation?}`. 422 `NO_APPROVED_BUDGET`, `ACTIVITY_NOT_SPENDABLE`, `OVERSPEND_EXPLANATION_REQUIRED` |
| POST | `/expenditures/{id}/void` | recorder or budget approver: `{reason}`. 422 `ALREADY_VOIDED`. The row is kept and excluded from totals |

## Attendance, feedback and participation (`/api/v1`)
Aggregates: ministry leader, church-wide viewers (`MINISTRY_VIEW_ALL`, incl. the Administrator) and the activity's recording coordinator. Named attendance: `ATTENDANCE_VIEW_INDIVIDUAL` only.

| Method | Path | Notes |
|---|---|---|
| GET | `/activities/{id}/attendance` | sessions (voided flagged), totals, average, first-timers, capability flags |
| POST | `/activities/{id}/attendance-sessions` | `ATTENDANCE_RECORD` + assigned coordinator: `{sessionDate, title?, aggregateCount?, visitorCount, firstTimerCount, volunteerCount, notes?, records?[{userId? \| participantName?, category, firstTime, present}]}`. 422 `ACTIVITY_NOT_STARTED`, `ATTENDANCE_EMPTY`, `COUNT_EXCEEDS_TOTAL`, `NOT_A_MEMBER`, `DUPLICATE_ATTENDEE`, `ATTENDEE_IDENTITY` |
| GET | `/attendance-sessions/{id}/records` | `ATTENDANCE_VIEW_INDIVIDUAL`; audited |
| POST | `/attendance-sessions/{id}/void` | recorder or ministry leader: `{reason}`; 422 `ALREADY_VOIDED` |
| GET | `/activities/{id}/engagement` | own interest/feedback; interest count, rating statistics and anonymous comments only for those who may see aggregates |
| PUT / DELETE | `/activities/{id}/interest` | register / withdraw interest; 422 `ACTIVITY_CLOSED` |
| PUT | `/activities/{id}/feedback` | `FEEDBACK_SUBMIT`: `{rating 1-5, comments?}`; one per user, updatable; 422 `ACTIVITY_NOT_COMPLETED` |
| GET | `/ministries/{id}/participation` | leader or church-wide; monthly trend, average attendance and rating; `members` only with individual-data access |

## Outreach and spiritual development (`/api/v1`)
Aggregate figures only. Visible to the ministry's own leader (`OUTREACH_SUBMIT`) and church leadership (`ANALYTICS_CHURCH`); everyone else, including the System Administrator, gets 403 `ACCESS_DENIED`.

| Method | Path | Notes |
|---|---|---|
| GET | `/outreach/indicators` | the controlled indicator list with its type |
| GET | `/ministries/{id}/outreach?type=&page=&size=` | records; confidential narratives are withheld (`narrativeHidden`) unless you wrote them or are church leadership |
| POST | `/ministries/{id}/outreach` | own ministry's leader: `{type, indicator, periodStart, periodEnd, quantity?, narrative?, confidential?, activityId?}`. 422 `UNKNOWN_INDICATOR`, `INDICATOR_TYPE_MISMATCH`, `INVALID_PERIOD`, `PERIOD_IN_FUTURE`, `CONTENT_REQUIRED`, `NARRATIVE_REQUIRED`, `INVALID_ACTIVITY` |
| POST | `/outreach/{id}/void` | author or church leadership: `{reason}`; 422 `ALREADY_VOIDED` |
| GET | `/ministries/{id}/outreach/summary?from=&to=` | totals per indicator (voided excluded) |
| GET | `/outreach/summary?from=&to=` | `ANALYTICS_CHURCH`: totals per indicator and per ministry |

## Notifications, dashboard and exports (`/api/v1`)

| Method | Path | Notes |
|---|---|---|
| GET | `/notifications?unreadOnly=&page=&size=` | the caller's own notifications only |
| GET | `/notifications/unread-count` | `{count}` |
| POST | `/notifications/{id}/read` | 404 for someone else's notification |
| GET/PUT | `/notifications/preferences` | `{emailEnabled}`; returns `{emailEnabled,emailAvailable}`. Email copies (title and link only) are sent after commit only when `MAIL_ENABLED=true`, SMTP is set and the user has not opted out |
| POST | `/notifications/read-all` | `{updated}` |
| GET | `/dashboard` | `scope` CHURCH / MINISTRY / PERSONAL; sections are omitted (not zero) when the caller lacks the permission: `activitiesByStatus`, `upcoming`, `pending.{activitiesToApprove,reportsToReview,budgetsToDecide}`, `finance` (FINANCE_VIEW), `attendanceTrend` (6 months), `activeUsers` (USER_MANAGE) |
| GET | `/exports/{dataset}?format=csv\|xlsx\|pdf&ministryId=&from=&to=` | `EXPORT_DATA`. Datasets `activities`, `reports`, `objectives`, `finance` (ministryId required), `participation` (ministryId required), `outreach` (no ministryId = church-wide, `ANALYTICS_CHURCH`). 400 `INVALID_FORMAT` / `MINISTRY_REQUIRED`, 404 `UNKNOWN_DATASET`, 403 when the underlying data is not visible to the caller. Audited as `DATA_EXPORTED` |

## Activity documents (`/api/v1/activities/{id}/documents`)
| Method & path | Notes |
|---|---|
| GET | Lists non-removed documents; visible to anyone who can see the activity (others get 404) |
| POST (multipart `file`, optional `kind`=SUPPORTING\|EVIDENCE) | Ministry leader or assigned coordinator only. Max 10 MB; allow-list PDF, PNG, JPG, DOCX, XLSX, PPTX, TXT; the first bytes must match the extension. 415 `FILE_TYPE_NOT_ALLOWED` / `FILE_CONTENT_MISMATCH`, 413 `FILE_TOO_LARGE`. Audited `DOCUMENT_UPLOADED` |
| GET `/{docId}/download` | Attachment with `nosniff` and `no-store` |
| POST `/{docId}/remove` | `{reason}` required; uploader or ministry leader. The row is kept (audited `DOCUMENT_REMOVED`) |

Files are stored on disk under a random key (volume `uploads`, `CFAP_STORAGE_DIR`), never under the client's name.

## Report attachments (`/api/v1/reports/{id}/attachments`)
| Method & path | Notes |
|---|---|
| GET | Anyone who can see the report |
| POST (multipart `file`) | Author only (`REPORT_SUBMIT`) while DRAFT or RETURNED_FOR_REVISION (422 `REPORT_LOCKED` otherwise). Images are flagged as photos. Same file rules as activity documents |
| GET `/{id}/download` | Attachment download |
| POST `/{id}/remove` | `{reason}`; author while editable; the row is kept |

## Expenditure receipts
| Method & path | Notes |
|---|---|
| POST (multipart `file`) `/expenditures/{id}/receipt` | `EXPENDITURE_RECORD` and assigned coordinator; one receipt per expenditure (409 `RECEIPT_EXISTS`), same file rules as activity documents. Audited `RECEIPT_ATTACHED` |
| GET `/expenditures/{id}/receipt` | Finance viewers and the recorder only (administrator gets 403). Audited `RECEIPT_VIEWED` |

## Members portal
Public, no sign-in (`/api/v1/public/portal`): `GET /events` (approved or running, visible, upcoming; title, category, department, time, place only), `/announcements`, `/highlights`, `/updates` (activity updates and live broadcasts, live first), `/departments`, and `GET /media/{id}` (published posts only; supports HTTP Range so videos can be seeked).
Staff (`/api/v1/portal`, permission `PORTAL_MANAGE`, held by System Administrator and Pastor): `GET /posts?kind=&status=&page=&size=`, `POST /posts`, `PUT /posts/{id}`, `POST /posts/{id}/publish|unpublish|archive`, `POST /posts/{id}/media` (multipart `file`, optional `caption`), `POST /posts/{id}/media/{mediaId}/remove`, `GET /media/{mediaId}` (preview), `GET /events`, `PUT /events/{id}/visibility`.
Business errors: 422 `LIVE_LINK_NOT_ALLOWED` (only https YouTube, Vimeo or Facebook video links), 422 `LIVE_LINK_REQUIRED`, 415 for a disallowed or mismatching media type. Posts are archived, never deleted; removed media is marked, not erased.

## Membership self-service (`/api/v1/membership`, signed in)
`GET /departments` (active departments with the caller's own status MEMBER or PENDING), `POST /requests` (`ministryId`, optional `message`; 409 `ALREADY_MEMBER` / `ALREADY_REQUESTED`), `GET /requests/mine`, `POST /requests/{id}/cancel`, `GET /requests/incoming` (pending requests for departments the caller leads; all for administrators and MINISTRY_MANAGE; empty for everyone else; contact email shown only here), `POST /requests/{id}/decision` (`APPROVE` or `DECLINE` with a required note; approval adds the member through the normal member rules; other people get 404). Requests are never deleted and decisions are audited and notified.

## My participation
`GET /api/v1/membership/me` (signed in): the caller's own active departments (role, joined date), how many recorded attendance sessions they were present at, and their 20 most recent records. Voided sessions are excluded. It can only ever return the caller's own data. (RSVP for activities already exists as interest registration: `PUT/DELETE /api/v1/activities/{id}/interest`.)

## Portal proposals (department leaders)
Permission `PORTAL_PROPOSE` (Department Leader, Pastor, System Administrator) opens the same `/api/v1/portal/posts` endpoints with these limits for people who are not portal managers: only their own posts are listed, a post must name a department they lead, live broadcasts are refused (422 `PROPOSAL_NOT_ALLOWED` / `NOT_YOUR_DEPARTMENT`), and a post can be changed only while it is a draft (422 `POST_LOCKED`). `POST /posts/{id}/submit` moves a draft to PENDING and notifies reviewers; `POST /posts/{id}/return` (PORTAL_MANAGE, body `note`) sends it back with a reason; `publish` (PORTAL_MANAGE) makes it public and notifies the author. A PENDING post is never public.

## Live notifications
`GET /api/v1/notifications/stream` (signed in) is a server-sent-events stream; each new notification for the user arrives as an `notification` event with type, title, short message and the related entity, and the client then reads the full list through the normal API. The browser reads it with fetch because EventSource cannot send the access token. Notifications are created for: submissions and decisions (as before), department members when one of their activities is approved, and every enabled user when staff publish an event, announcement or live post.
Archive search (public): `GET /api/v1/public/portal/search?q=&kind=&year=&page=&size=` returns published posts of every type, newest first, including expired ones that have left the news page. Every word in `q` must appear in the title or text (case-insensitive; `%` and `_` are matched literally), `kind` is one of ANNOUNCEMENT, HIGHLIGHT, UPDATE, LIVE, EVENT (400 `INVALID_KIND` otherwise), `year` is 2000-2200 (400 `INVALID_YEAR`), `size` is capped at 20. `GET /search/years` lists the years that have posts. Drafts, pending, archived and unpublished posts never appear.

Portal additions: post kind `EVENT` (needs `eventAt`, optional `location`), media type `FILE` (PDF, DOCX, XLSX, PPTX, TXT up to 10 MB, downloaded as attachments), and public `GET /api/v1/public/portal/event-posts`.

## Settings (`/api/v1/settings`, SETTINGS_MANAGE)
`GET` returns the system name, church name, abbreviation, brand colours and currency; `PUT` updates them (colours as #RRGGBB, currency as 3 letters) and audits the change. The public `/api/v1/public/branding` reflects it immediately.

## Performance
- GET `/api/v1/ministries/{id}/performance`: leader or `MINISTRY_VIEW_ALL` only (403 otherwise). Activities by status (others' drafts excluded for non-leaders), `completionRate` = completed / (approved + in progress + delayed + completed), reports by status, objectives with progress, objective progress average, recently completed.

## Other
- GET `/api/v1/roles` (`USER_MANAGE` or `ROLE_MANAGE`): roles with their permissions.
- GET `/api/v1/audit-logs` (`AUDIT_VIEW`): filters `action`, `entityType`, `actor`, `from`, `to`, `page`, `size`.
- GET `/api/v1/public/branding`: configurable branding (public).

## Token model
Access token: HS256 JWT, 15 min, claims `sub`, `email`, `roles`, `perms`, `mcp`. Refresh token: 256-bit random, 7 days,
HttpOnly + SameSite=Strict cookie scoped to `/api/v1/auth`, stored server-side only as a SHA-256 hash and rotated on every use;
presenting an already-rotated token revokes the whole session family.

## Two-step sign-in
`POST /api/v1/auth/login` returns `data.mfaRequired: true` and a one-time `mfaToken` (no access token, no cookie) when the account has two-step sign-in. `POST /api/v1/auth/mfa/verify` with `{mfaToken, code}` (an app code or a recovery code) then returns the normal session and sets the refresh cookie. Errors: 401 `INVALID_MFA_CODE`, 401 `MFA_CHALLENGE_EXPIRED` (5 minutes or 5 wrong tries: sign in again), 423 `ACCOUNT_LOCKED`. A session response also carries `mfaSetupRequired` (the church requires it and this person has not set it up); the access token is then limited to the endpoints below.

Signed-in person (`/api/v1/auth/mfa`): `GET` (status: enabled, requiredByPolicy, recoveryCodesLeft), `POST /setup` (secret, otpauthUri and an SVG QR as a data address; still off), `POST /confirm {code}` (turns it on, returns the 10 recovery codes once), `POST /disable {password, code}` (422 `MFA_REQUIRED_BY_POLICY` while required), `POST /recovery-codes {code}` (replaces all codes). A wrong code here is 400 `INVALID_MFA_CODE`, never 401, so a browser does not read it as an expired session. Administrator: `POST /api/v1/users/{id}/mfa/reset` (USER_MANAGE; 204; 422 `USE_DISABLE_INSTEAD` for yourself). Settings: `PUT /api/v1/settings` accepts `mfaRequired` (422 `ENROLL_FIRST` until the caller has enrolled). While required and not set up, other endpoints answer 403 `MFA_SETUP_REQUIRED`.

## Dashboard additions
`GET /api/v1/dashboard` also returns, each only when the caller may act on it (otherwise the field is absent): `attention` (list of `{key, label, count, link}`, only items above zero; for everyone, at least unread notifications), `trends` (`activitiesCompleted` and `attendance` as `{current, previous}` for this month and last, church and department scope), `departments` (`{id, name, activitiesLast90Days, lastActivityAt}`, church scope or the departments you lead), `portal` (PORTAL_MANAGE: `publishedLast30Days, upcomingEvents, liveNow, awaitingReview`) and `security` (USER_MANAGE: `activeAccounts, twoStepAccounts, twoStepRequired, failedSignIns7Days, lockedAccounts, demoAccountsActive, neverSignedIn`; counts only).

## Members portal engagement (public forms)
All public forms need a **quick check**: `GET /api/v1/public/challenge` returns `{question, token}` ("What is 4 + 5?"). Send `challengeToken`, `challengeAnswer` and an empty `website` field with the form. A token works once and expires after 15 minutes. At most 6 submissions per form per address per 10 minutes (429 `RATE_LIMITED`). A wrong answer or a filled `website` is 400 `CHALLENGE_FAILED`.

| Endpoint | Purpose |
|---|---|
| `POST /api/v1/public/portal/events/{id}/signup` and `/event-posts/{id}/signup` | "I'm coming": `name`, `contact` (email or phone), `guests` 1–10, `consent`. The same contact signing up again updates the sign-up. 404 for a past or hidden event. Returns `{people, guests}`. |
| `GET /api/v1/public/portal/signup-counts` | Map of event id → number of sign-ups (numbers only). |
| `POST /api/v1/public/portal/prayer` | `request`, optional `name` and `contact`, `consent`. |
| `POST /api/v1/public/register` | Asks for a member account (`firstName`, `lastName`, `email`, `phone?`, `password`, `consent`). Always 202 `{received:true}`, whether or not the email exists. |
| `GET /api/v1/public/portal/sermons?series=&speaker=&year=&q=&page=` and `/sermons/facets` | The sermon archive and its filters. |
| `GET /api/v1/public/portal/visit` | Address, service times, map link and phone set on the Settings page. |

Staff endpoints: `GET /api/v1/portal/signups?activityId=|postId=` (portal managers, activity approvers, the department leader, or the post's author; 404 otherwise); `GET /api/v1/prayer?status=` and `PUT /api/v1/prayer/{id}` (permission `PRAYER_MANAGE`; status `NEW|PRAYING|FOLLOWED_UP|CLOSED`, closing clears the contact); `GET /api/v1/registrations` and `POST /api/v1/registrations/{id}/decision` (`APPROVE|DECLINE`, permission `USER_MANAGE`). Signing in with a pending account returns 403 `REGISTRATION_PENDING`. Posts accept kind `SERMON` with `series` and `speaker`. `PUT /api/v1/settings` accepts `address`, `serviceTimes`, `mapUrl` (https only, else 422 `MAP_LINK_NOT_ALLOWED`) and `phone`.

## Pastoral care (permission `CARE_MANAGE`)
`GET /api/v1/care?view=mine|open|overdue|closed&kind=&page=&size=`, `GET /api/v1/care/{id}` (with notes), `GET /api/v1/care/owners` (people who can own an item), `POST /api/v1/care` and `PUT /api/v1/care/{id}` (`kind` VISITOR_FOLLOWUP|CARE_VISIT|PRAYER_NEED, `personName`, `contact?`, `summary`, `ownerId`, `dueOn`), `POST /api/v1/care/{id}/notes`, `POST /api/v1/care/{id}/close` (`status` DONE|CANCELLED and a required `outcome`), `POST /api/v1/care/{id}/reopen`. The owner must hold `CARE_MANAGE` (422 `INVALID_OWNER`). A closed item cannot be edited (422 `ITEM_CLOSED`). Nothing is deleted.
