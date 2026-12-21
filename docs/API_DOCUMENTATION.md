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

## Other
- GET `/api/v1/roles` (`USER_MANAGE` or `ROLE_MANAGE`): roles with their permissions.
- GET `/api/v1/audit-logs` (`AUDIT_VIEW`): filters `action`, `entityType`, `actor`, `from`, `to`, `page`, `size`.
- GET `/api/v1/public/branding`: configurable branding (public).

## Token model
Access token: HS256 JWT, 15 min, claims `sub`, `email`, `roles`, `perms`, `mcp`. Refresh token: 256-bit random, 7 days,
HttpOnly + SameSite=Strict cookie scoped to `/api/v1/auth`, stored server-side only as a SHA-256 hash and rotated on every use;
presenting an already-rotated token revokes the whole session family.
