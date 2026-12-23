# Insurance Brokerage: owner decisions, audit findings and limits

## 1. Owner decisions on record

| Date | Decision |
| --- | --- |
| 2026-12-18 | First round: behaviour-preserving safe fixes first (0835) |
| 2026-12-18 | Commission payer: **both**, as two separate processes (insurer commission; client fees and optional client invoice) |
| 2026-12-18 | VAT: a per-company setting, zero by default, filled in only after the tax adviser confirms (0836) |
| 2026-12-18 | Lines of business: all, configurable (code-defined list for now) |
| 2026-12-23 | Clawbacks are allowed on cancelled policies (0919) |
| 2026-12-23 | Cancel credits the whole open balance, same rights as a manual credit note, company setting off by default (0934) |
| Standing | No FAIS, FICA, POPIA or other compliance claim; records and controls only |
| Standing | No second general ledger; only commission invoices, payments and credit notes post |
| Standing | AI is paused: no AI in advice or placement |
| Standing | No client identity numbers anywhere in the module |

## 2. Audit findings BRK-01 to BRK-15 (the table in `BROKERAGE_STATUS.md` is the original audit, written before the fixes)

| Finding | Status |
| --- | --- |
| BRK-01 who is invoiced | Decided: two processes. Insurer side built (agreements, expected, statements, clawbacks); client invoice optional |
| BRK-02 VAT zero | Setting built (0836); the figure is the owner's and tax adviser's |
| BRK-03 payment never clears receivable | Payments with a "Paid into" bank account post once; payments without one do not (older not back-filled) |
| BRK-04 cancel leaves revenue | Expected commission voided, invoices flagged, credit notes (manual and optional automatic), clawbacks |
| BRK-05 edit after activation | History records changes (0840); the issued invoice is still not rewritten; use a credit note and re-issue as the accountant advises |
| BRK-06 zero premium | No invoice, no journal (0845) |
| BRK-07 ownership checks | Fixed in 0835 |
| BRK-08 input checks | Fixed in 0835 (rates 0 to 100, dates, lists) |
| BRK-09 renewal chain | Whole chain (up to 50 terms) |
| BRK-10 reminders | At 30, 14 and 7 days, to admins and the adviser, by client name (0844) |
| BRK-11 invoice numbers | One running number per company (0841) |
| BRK-12 permissions | Adviser access, branches, see-all, split rights |
| BRK-13 history | Built (0840), extended |
| BRK-14 tests | Rules and web tests exist (`IB_12`) |
| BRK-15 PARTIAL colour | Fixed |

## 3. Not built

| Area | Note |
| --- | --- |
| Insurer feeds or quote APIs | Quotes are typed in |
| Refunds of money received | Credit notes only reduce what is owed |
| Insurer-side receivable in the ledger | Statements and matching are records only |
| Pro rata invoice formulas | Only the days-left clawback suggestion exists |
| Payout of adviser shares | Statement is information only |
| Editable list of lines of business, frequencies | Code-defined |
| Client login portal | Only the private read-only link |
| E-signature, e-mailing the link | Staff send the link themselves |
| Automatic compliance checks (FICA risk scoring, CPD targets, complaint deadlines) | Records only, no targets |
| Policy-level history of premium edits beyond change history | Not built |
| Profit or margin reporting | No costs are recorded |

## 4. Stale text to be aware of

`BROKERAGE_STATUS.md` still lists several features under "Not built (from the plan)" that were built later (agreements, statements, splits, client fees, leads, onboarding, representatives, quotes, endorsements, claims, complaints, branches). The changelog and these IB documents are current; the audit table is a historical record.

## 5. Open owner questions

Module catalogue price and activation for Insurance Brokerage; whether Leads sits after Clients in the navigation; whether to build refunds, insurer receivables or pro rata invoices; the correct VAT treatment; whether the client commission invoice should stay on by default for new companies.
