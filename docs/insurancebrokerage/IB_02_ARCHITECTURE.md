# Insurance Brokerage: architecture

## Stack

Spring Boot 3.4.5 (Spring Modulith, Java 21), PostgreSQL 16 with Flyway, JPA plus JdbcTemplate for set-based queries, Lombok. Web: React, Vite, TypeScript, React Query, vitest.

## Package layout (`platform/src/main/java/za/co/handyflow/platform/insurancebrokerage`)

| Package | Holds | Classes |
| --- | --- | --- |
| `api` | REST controllers under `/api/v1/insurance-brokerage` (plus the public client-link controller) | 28 |
| `application/internal` | Services, the daily scheduler, the number generator | 33 |
| `domain/rules` | **Pure rules** (no database, no clock): `InsBrokRules` (about 1200 lines), `InsBrokCreditNoteRules`, `InsBrokClientLinkRules`, `InsBrokDocumentRules` | 4 |
| `domain/model` | The four JPA entities: `InsBrokClient`, `InsBrokInsurer`, `InsBrokPolicy`, `InsBrokCommissionInvoice` | 4 |
| `domain/repository` | Spring Data repositories | 4 |
| `dto` | Request and response records | 60 |

Most other tables are read and written with `JdbcTemplate` in their service, not by entities. The full class list with each class's comment is `reference/IB_CODE_MAP.md`.

### Conventions

- **Plain entities** with raw UUID tenant ids and String status fields (the "provider module" convention shared with the Collections and Recruiter agency modules), mirroring `CollAgencyCommissionInvoice` for the invoice lifecycle.
- **Rules first.** Checks, calculations and state moves are pure functions in `InsBrokRules` and are tested without Spring. Services check who is asking, apply a rule, write, and record history.
- **History** is written in the same transaction as the change (`InsBrokHistoryService.record(tenant, entityType, entityId, action, summary)`), never blocks the change, and has no update or delete path.
- **Access** is decided in one place: `InsBrokAccessService` (`requireClient`, `scope`/`clientScope`, `seesEverything`, `currentUser`). Lists ask it for the person's limits instead of each doing its own adviser check.
- **Module boundary.** Accounting is reached only through `AccountingFacade` (`postOnceOrRecord`); files through `FileStorageService` with `FileSignatureRules`; notifications through the platform notification service. Spring Modulith enforces what the module may depend on in `package-info.java`.

## Key flows

### Policy to commission

```
QUOTE ──bind──▶ BOUND ──activate──▶ ACTIVE ──lapse──▶ LAPSED ──reinstate──▶ ACTIVE
   │                                  │  ▲ renew (new row in ACTIVE)
   └────────── cancel (reason) ───────┴──▶ CANCELLED       expiry sweep ──▶ EXPIRED
```

`activate()` and `renew()` are the two ways a row becomes ACTIVE, and both call `InsBrokPolicyService` hooks that (1) record **expected commission** for the term and (2) raise the **client commission invoice** (unless a company has turned that off, or the premium is zero). The invoice posts one journal to Accounting. Details in `IB_06`.

### Money in

Insurer statement lines (typed or CSV) → suggested match by policy number → a person confirms → received vs expected shown as a difference. Client commission invoices take payments (optionally posted to a bank account), credit notes and, when cancelling, optionally an automatic credit note.

### Client link

A staff member makes a link; the secret (256 random bits) is shown once, only its SHA-256 is stored; the public page re-checks it on every call and shows a read-only view.

## Scheduled work

One job: `InsBrokNotificationScheduler`, daily at **10:30 SAST**: expiry reminders at 30, 14 and 7 days (once per stage) to the company's administrators plus the client's adviser, and marking policies **EXPIRED** the day after their end date when there is no renewal. See `IB_08`.

## Web structure (`handyflow-web/src/pages/insurance-brokerage`)

`InsuranceBrokeragePage` hosts the sections; one `*Tab.tsx` per screen with `*.logic.ts` files holding the pure screen rules (validation, labels, grouping) next to `*.logic.test.ts`. Shared `lookups.ts` has the base path and paged-response helper. Public page: `pages/insurance/BrokerageClientPortalPage.tsx`. The client link is the only unauthenticated surface, with a `PatternLimit` in `RateLimitFilter` and a pinned entry in `PublicPathsPinnedTest`.

## Tests

See `IB_12_TESTING.md`: 11 Java test files and 23 web test files cover the module (rules, wiring, logic).
