# CFAP MinistryTrack – System Architecture

## 1. Overview
A modular monolith (no microservices): Angular SPA → nginx → Spring Boot REST API → PostgreSQL.

```mermaid
flowchart LR
  B[Browser: Angular 22 SPA] -->|HTTPS| N[nginx: static files + /api reverse proxy]
  N -->|/api/v1/*| A[Spring Boot 4 API]
  A --> P[(PostgreSQL 16)]
  A -.-> O[(Object storage: documents, receipts, photos)]
  A -.-> M[SMTP: optional email]
```

The browser only ever talks to one origin, so CORS is needed only for local `ng serve` (proxied anyway).

## 2. Technology (as built)
| Layer | Choice |
|---|---|
| Backend | Java 21, Spring Boot 4.2.1, Spring Security, Spring Data JPA/Hibernate, Liquibase, springdoc 3.3, Maven wrapper |
| Frontend | Angular 22 (standalone, signals, Reactive Forms, Router), Tailwind CSS 4, Angular Material (installed, themed on first use), Apache ECharts, RxJS, Vitest |
| Database | PostgreSQL 16 (tests run the same migrations on H2 in PostgreSQL mode) |
| Delivery | Docker, Docker Compose |

## 3. Backend structure (`com.cfap.ministrytrack`)
Packages are organised by business domain; each owns its entities, repositories, services, controllers, DTOs and mappers.
Created so far: `common` (api envelopes, exceptions), `config` (security, OpenAPI), `settings`.
Planned (added with their phase): auth, users, roles, ministries, members, objectives, performance, activities,
approvals, tasks, reports, budgets, expenditures, attendance, outreach, notifications, analytics, audit.

Rules: controllers are thin; business rules live in services; entities never leave the service layer (DTOs only);
authorization is enforced server-side with `@PreAuthorize` permission checks **plus** resource-level checks
(ministry scoping) inside services.

## 4. Frontend structure (`frontend/src/app`)
`core/` (models, services, interceptors, later auth + guards) · `shared/components` · `layout/` (shell, sidebar,
header, footer) · `features/<module>` (lazy-loaded routes). The frontend never re-implements business rules; guards
and hidden menu items are UX only.

## 5. API conventions
- Base path `/api/v1`; JSON; plural nouns; kebab-case paths.
- Success: `{ "success": true, "data": …, "timestamp": … }`. Lists: `data = { items, page, size, totalItems, totalPages }`
  with `?page=0&size=20&sort=field,desc` plus per-resource filters.
- Error: `{ "success": false, "status", "code", "message", "fieldErrors": [{field,message}], "path", "timestamp" }`.
- Status codes: 200/201/204 success · 400 validation (`VALIDATION_FAILED`) · 401 `UNAUTHENTICATED` · 403 `ACCESS_DENIED` ·
  404 `NOT_FOUND` · 409 `CONFLICT` (optimistic lock / uniqueness) · 422 business rule (specific `code`, e.g. `ILLEGAL_STATUS_TRANSITION`).
- State changes are explicit action endpoints (`POST /activities/{id}/submit|approve|reject`), never a free-form status PUT.
- Dates ISO-8601, instants in UTC; money as decimal strings/numbers with currency from settings.
- OpenAPI at `/swagger-ui.html` and `/v3/api-docs` (disabled in the `prod` profile).

## 6. Security model
- Argon2/BCrypt-hashed passwords (BCrypt cost 12 is configured), short-lived JWT access tokens (in memory on the client),
  rotating opaque refresh tokens stored only as SHA-256 hashes, delivered in an HttpOnly, Secure, SameSite=Strict cookie.
  Refresh/logout endpoints are CSRF-protected. (Implemented in Phase 2.)
- Permission-based RBAC (`roles` → `permissions`) + resource scoping by ministry membership.
- System Administrator has **no** finance, individual-attendance, or outreach permissions by default.
- Deny-by-default filter chain, JSON 401/403, HSTS, nosniff, frame-deny, CSP; login rate limiting and lockout (Phase 2).
- Secrets only from environment; `prod` profile has no defaults. Audit log for sensitive actions.

## 7. Activity workflow (state machine, enforced in the service layer and recorded in `activity_progress`)
```
DRAFT → SUBMITTED → APPROVED → IN_PROGRESS → COMPLETED
          │  └→ DRAFT (rejected / revision requested, comment mandatory)
          └ (no approval required: DRAFT → APPROVED on submit by policy)
IN_PROGRESS ⇄ DELAYED ;  any non-terminal → CANCELLED (reason mandatory)
```
Report workflow: `DRAFT → SUBMITTED → UNDER_REVIEW → APPROVED | RETURNED_FOR_REVISION → (resubmit as new version)`.
