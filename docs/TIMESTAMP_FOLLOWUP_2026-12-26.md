# Timestamps: what "the servers run in South African time" changes (26 Dec 2026)

Report only. No code or data was changed. This follows `TIMESTAMP_AUDIT_2026-12-23.md`, whose open question was whether the production servers run in UTC. **Your answer: no, they run in South African time (SAST, UTC+02:00).**

## What that means
- A plain `TIMESTAMP` column (about 950 columns, 450 tables; the largest are HR, Clinic, Accounting, Contracting) holds a clock reading with no zone. On your hosts every such value written by `now()` or by the application was written as **South African wall-clock time**, not UTC. Reading it back in the same zone is consistent, so nothing is wrong on screen today.
- `TIMESTAMPTZ` columns (about 2,900) hold true instants and are correct whatever the host zone is.
- The shared `Clock` is UTC, and `BusinessCalendar` decides the business day in the tenant's zone. Both are fine.

## The trap to avoid
**Step 1 of the 23 Dec suggested order ("set the JVM and JDBC zone to UTC") must not be done first.** It was written assuming UTC hosts. Done now, every existing plain `TIMESTAMP` value would be read as UTC and shown two hours early, and new values would be written two hours different from old ones in the same column. Nothing would error. The same applies to moving the servers to a host in another zone, or restoring a backup onto one.

## Safe order (each its own patch, each approved first)
1. **Check only** (this patch): run `docs/ops/timestamp_zone_check.sql` read-only on a copy and confirm the database zone and a sample of plain-timestamp columns agree with South African time.
2. **Convert plain `TIMESTAMP` to `TIMESTAMPTZ`, one module at a time**, with `USING col AT TIME ZONE 'Africa/Johannesburg'` (reading the old values as South African time, which is what they are). Test on a copy of real data first. South Africa has no daylight saving, so the conversion is exact; the only ambiguity is rows written while a host was briefly on another zone, which the check script helps find.
3. **Only after a module is converted**, set the JVM and JDBC zone to UTC. Converting and then switching is safe; the other order is not.
4. Then the 316 `LocalDate.now()` files, the hard-coded `Africa/Johannesburg` places, the 24 `LocalDateTime` files, the frontend helper and the offline apps, as listed on 23 Dec.

## Recent patches
Patches 1016 to 1022 follow each table's neighbours: the payment-event tables use `TIMESTAMPTZ`; the Clinic tables added in 1499, 1501, 1503 and 1511 use plain `TIMESTAMP`, like the rest of Clinic. On your hosts that is consistent today and converts with the rest of Clinic in step 2. I did not change them.

## Questions for you
- Is the **database** server zone also South African time (the script shows it), and is it the same on every environment, including any staging copy and the machine that makes backups?
- Has any production host ever run in another zone (a cloud default of UTC, for example), even for a day? If so, rows from then are an hour offset and need looking at before conversion.
- Which module should step 2 start with? Smaller and less sensitive first is safer (Catalogue or Desk, rather than Accounting or HR).
