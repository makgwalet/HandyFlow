# Collections changelog

## 0529 — Collections Agency: trust controls, first slice

**What changed (Collections Agency only; Debt Collection untouched)**
- A debtor payment is refused (409 `DUPLICATE_RECEIPT_REFERENCE`) when the same reference was already recorded for that client. Blank references are still allowed. Comparison ignores case.
- New `POST /api/v1/collections-agency/trust-transactions/{id}/reverse` (ADMIN, reason required). It adds a `REVERSAL` row pointing at the receipt, puts the amount back on the debtor's balance (never above the original debt; a RECOVERED account reopens as IN_PROGRESS) and lowers the client's trust balance. Refused with 409 `RECEIPT_NOT_REVERSIBLE` if already reversed, not a receipt, or the money has already been remitted. The receipt row is never edited.
- New `GET /api/v1/collections-agency/clients/{id}/trust-reconciliation`: receipts, reversals, remittances, expected balance (receipts − reversals − remittances), the balance recorded on the client, the difference and whether they match.
- Fixed the commission invoice and remittance notes, which printed a literal `%%` (now `%`).
- Migration V1184: `reverses_transaction_id`, `REVERSAL` type, a check that a reversal always names its receipt, and a unique index so a receipt can be reversed once. Safe to re-run.

**Known limits**
- An overpayment still clamps the debtor balance to zero, so reversing it cannot restore more than the original debt. Separate overpayment tracking is not built yet.
- No screens yet: these are API only. The existing agency page has no tests or trust screens.
- Two-person remittance, recorded bank payment reference, commission expenses and the VAT decision are not built (VAT and self-approval still need your decisions).
- No audit-trail entry beyond the ledger row itself (the Agency module does not use the audit facade today).

**Checked**
- `CollAgencyTrustRulesTest` (4 tests: duplicate reference, reversal rules, reconciliation sums) compiled and passed in my workspace.
- V1184 applied twice to a scratch PostgreSQL 16 on the Agency tables: re-run is clean, a second reversal of the same receipt and a reversal with no target are both rejected by the database.
- Parse-level and project-source argument check of all changed Java files: clean.

**Not run**
- Maven compile and Spring start (Maven Central is blocked from my workspace), so the service, controller and repository query changes are unproven until you build.
- `CollAgencyReversalModelTest` (needs JPA/Lombok to compile; written, not run).
- The new endpoints against a running app.
