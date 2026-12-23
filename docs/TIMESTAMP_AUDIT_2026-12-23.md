# Timestamp audit, 23 Dec 2026

You asked for an audit before changing anything: `created_at` columns, API DTOs, scheduled jobs, reports and frontend formatting, against the rule of 23 Dec (UTC instants in the database, ISO 8601 with Z in APIs, the tenant's IANA zone for display, date types for business dates, device-local time plus server time for offline events). This is a count from reading the code and migrations. **Nothing was changed, and nothing was run against a real database or server.** Figures are from searches, so treat them as sizes, not exact inventories.

## What already follows the rule
- `tenants.time_zone` exists (V861, IANA id, checked by pattern, default `Africa/Johannesburg`). `BusinessTime` and `BusinessCalendar` decide which business day, week or month an instant belongs to and say they never read the server's zone. 64 files use `BusinessCalendar` and 85 use `BusinessTime`.
- The shared `Clock` is UTC (`ClockConfig`).
- About 2,870 column definitions in the migrations are `TIMESTAMPTZ`. About 1,070 entity files use `Instant`, which Spring writes as ISO 8601 with Z by default.
- Warehousing storage, activity accrual and back-fill decide the day in a configured zone, not the server's.

## Findings

| # | Finding | Size | Risk |
|---|---|---|---|
| T-1 | **Plain `TIMESTAMP` (no time zone) columns.** Tables created with a bare `TIMESTAMP` type, mostly in older modules, defaulting to `now()`. None were converted later. | 948 columns in 451 tables. Largest: HR 101, Clinic 95, Accounting 85, Contracting 56, CRE 56, Earthmoving 45, Desk 39, Catalogue 31, Supply Chain 30, Admin 28, Property 25 | A plain `TIMESTAMP` keeps whatever clock reading it was given. If the database session zone or the JVM zone is ever not UTC, new values, defaults and reads disagree by the offset and history shifts. Nothing in the code or config I read forces either to UTC (no `hibernate.jdbc.time_zone`, no `user.timezone`, no `TZ` setting found). It works only if the hosts happen to be UTC. **Not verified on your servers.** |
| T-2 | **`LocalDateTime` in entities and DTOs** (no zone or offset). 9 entity files (Events, Booking Agency, Project RFIs, UI preferences) and 15 DTO files (Events, Booking Agency, Property, HR, Projects) | 107 files use `LocalDateTime` at all; 30 in Events, 23 in Booking Agency, 15 in Bookings, 11 in Property | These go out in JSON without Z, so the client cannot tell the zone. Some may be deliberate "wall-clock at the venue" values (Events has its own `timezone` column); others are real instants. Needs a per-field decision. |
| T-3 | **Dates taken from the server clock without a zone**: `LocalDate.now()` or `LocalDateTime.now()` | 316 files with `LocalDate.now()` (Legal Compliance 36, Debt Collection 29, Property 28, Accountant 25, Collections Agency 23, Supply Chain 21, Insurance Brokerage 17, Fleet 15); 14 `LocalDateTime.now()` in 6 files (Projects 6, Identity 4, Property 3) | On a UTC host a South African "today" is wrong from 00:00 to 02:00 (as the `BusinessTime` comment itself says). `BusinessTime.sastToday()` exists as the minimal fix but covers South Africa only, not each tenant's zone. |
| T-4 | **Hard-coded `Africa/Johannesburg`** in jobs and services (Fuel 9, Projects 6, Accountant 5, Tasks 4, Marketing 8, Internal Audit 4, Booking Agency 4, Warehousing billing day 3, Usage 3, Supply Chain 6, Property 3) and in some SQL (Desk usage meters, V1052) | about 76 hits in the web too | Correct for South African tenants today, but a tenant on another zone is silently treated as Johannesburg. Matches your "do not hard-code" point. |
| T-5 | **Frontend formatting is mixed.** 967 `toLocale*String` calls, 16 `Intl.DateTimeFormat`, 119 `timeZone:` options, 76 hits naming Johannesburg or +02:00, 1,520 `new Date(` calls, about 41 that parse a date-only string | | `new Date("2026-12-23")` is read as UTC midnight and can display the previous day west of UTC. `toLocale*` without `timeZone` uses the browser's zone, not the tenant's. Several modules define their own zone constant (Tasks `BUSINESS_TZ`, Clinic `CLINIC_TZ`). I found no single place that hands the tenant zone to every screen. |
| T-6 | **Offline events** (HandyFarm, POS, Security guard app) | | The decision needs device-local time with offset plus server-received time. I did not audit those apps in this pass; each needs its own check. |
| T-7 | **Reports and exports.** Not audited line by line. Reports that group by day or month must use the tenant zone (the warehouse and fuel ones do; others are among the 316 in T-3). | | |

## Suggested order (each a separate patch, each approved first)
1. **Make the host zones safe without touching data**: set the JVM and JDBC time zone to UTC (`hibernate.jdbc.time_zone=UTC`, `-Duser.timezone=UTC`) and check the database server zone, so T-1 cannot bite. Needs your confirmation of how the servers are set up first.
2. **Convert plain `TIMESTAMP` columns to `TIMESTAMPTZ`, one module at a time**, interpreting existing values as UTC after confirming the hosts were UTC (a data change: needs a copy of real data to test on).
3. **Per-field decision on the 24 `LocalDateTime` files** (instant, or deliberate venue wall-clock with the zone beside it).
4. **Replace `LocalDate.now()` and hard-coded zones** with the tenant's zone through `BusinessCalendar`, module by module, starting with jobs (Fuel, Projects, Accountant, Tasks).
5. **One frontend helper** that formats instants and date-only values in the tenant's zone, then move screens across; add a lint rule against `new Date("YYYY-MM-DD")`.
6. **Offline apps** check (T-6).

## Questions for you
- Are the production application and database servers set to UTC today? (This decides how urgent T-1 is.)
- Should step 1 be the next patch?
