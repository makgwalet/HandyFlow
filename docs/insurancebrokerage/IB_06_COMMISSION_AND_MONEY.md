# Insurance Brokerage: commission and money

**Two separate money processes, by owner decision (18 Dec 2026):** (1) commission the **insurer** pays the brokerage, tracked as agreements → expected commission → statements → matching → clawbacks; and (2) what is charged to the **client**: the optional commission invoice, and client fees. Only the commission invoice, its payments and its credit notes touch the ledger. Nothing here is accounting, tax or legal advice: the VAT treatment, whether and how to invoice clients for commission, and refunds belong with the brokerage's accountant and tax adviser.

## 1. Insurer commission agreements (`InsBrokCommissionAgreementService`, V1374)

- Insurer, **cover** (blank means all covers), rate **0 to 100**, start date, optional end date. Admin adds and ends; any brokerage role reads.
- **Never edited.** To change a rate, end the old agreement and add a new one, so the rate in force for an earlier policy can still be seen. Overlapping agreements for the same insurer and cover are refused.
- Nothing here touches the ledger.

## 2. Expected commission (`InsBrokExpectedCommissionService`)

- When a policy is **activated or renewed**, one row per policy term: **premium × rate**, to the cent (HALF_UP). Statuses `EXPECTED` or `VOID`.
- **Rate order:** the policy's own rate, then the insurer agreement in force on the policy's start date (an exact cover beats an all-covers agreement; a later start beats an earlier one), then the client's default. **If no rate exists, nothing is guessed:** no row is created.
- A record only: no invoice, no ledger entry. Policies activated before V1374 have no expected row and are not back-filled.
- **Cancel** marks the row `VOID`. **Lapse** keeps it and shows it as at risk.
- A zero-premium activation records no expected commission and no invoice.

## 3. Insurer statements and matching (`InsBrokStatementService`, V1375, V1376, CSV in 0865)

- A statement (insurer, reference unique per insurer ignoring case, dates) is typed in; **lines** are typed, or read from a **CSV in the browser**: commas, semicolons or tabs; quoted cells; amounts like `1 234,50`, `R1,234.50`, `(120.00)` or `-120` (a **charge back**). Staff pick which column is policy number, description and amount. Rows with no usable amount, a zero amount or over-long text are **left out and listed with their row number**. The server takes at most **500 lines at a time, checks them all first and adds all or none**; the file itself is **not stored**; the history says "N lines added from a file".
- A line amount is **never zero**; a negative line is a charge back.
- **Suggestions** (system never matches by itself): a line is suggested against one expected commission only when its policy number (ignoring case and spaces) points to exactly one open expected commission for that insurer, or, with several, exactly one whose outstanding amount equals the line. Otherwise nothing is suggested.
- A **person confirms** a match; the expected commission must belong to the statement's insurer and not be void. Several lines may match one expected commission (part payments); unmatch is allowed while open.
- **Closing** a statement locks it (no add, remove, match or unmatch; **no reopen**); unmatched lines stay on record as unmatched.
- **Differences are shown, never corrected:** the expected table shows Received and Difference (paid more, short by, matches).
- Posts nothing to the ledger. When adviser or branch access is on, statements are **admin or see-all only**.

## 4. Clawbacks (`insbrok_clawbacks`, V1376; 0918, 0919)

- A **clawback** is the commission the insurer takes back after cancellation or lapse. **Staff enter the amount** (no formula is imposed); more than zero, a reason, who and when. It is **withdrawn (kept on record), never deleted or edited**. The total taken back cannot exceed what was expected.
- **Allowed** when the expected row is `EXPECTED`, or `VOID` because the **policy is cancelled** (owner decision 2026-12-23: `InsBrokRules.clawbackAllowed`).
- **Suggested amount** (0918): expected commission × **days left after the date ÷ days in the term**, to the cent (HALF_UP), never more than still expected after earlier clawbacks; before the term starts the whole term is left; on or after the end, nothing. **The rule is the owner's, not any insurer's:** check each suggestion against the insurer's own terms. The endpoint only reads and nothing is recorded by suggesting.
- When the insurer charges the amount back on a statement, a person matches that negative line to the expected commission so the received figure falls to match.

## 5. The client commission invoice (`InsBrokCommissionInvoiceService`, `InsBrokCommissionInvoice`)

- A **company setting** "client invoice on activation" (default **on**; admin can turn it off). When on, activating or renewing a policy raises **one invoice per policy term**: commission = premium × rate (to the cent), **VAT from the company's rate** (`InsBrokRules.vat`; zero until set), total, invoice date today, **due in 30 days**, status `DRAFT → SENT` immediately, then `PARTIAL` / `PAID` as payments arrive, or `CREDITED` (below).
- **Rate:** the policy's rate, else the client's default; **if neither is set, activation fails loudly** rather than guessing.
- **Numbers:** one running company number `IB-CI-00001…` (V1378); old duplicate numbers stay as they are.
- **Posting (the only ledger path):** `Dr 1100 Accounts Receivable, Cr 4000 Revenue, Cr 2100 VAT Output` (VAT line only when VAT is above zero) through `AccountingFacade.postOnceOrRecord`. If an account is missing the failure is **recorded for the accountant** ("post it by hand, then dismiss this") and the sale is not blocked. Account codes are constants in the service (`AR_ACCOUNT_CODE`, `REVENUE_ACCOUNT_CODE`, `VAT_ACCOUNT_CODE`).
- **Zero premium:** no invoice, no expected row, no ledger entry; the policy history says so.
- **Payments** (`POST /commission-invoices/{id}/payments`): the server refuses zero, more than the balance, and the **same amount on the same invoice within 2 minutes**; each payment leaves a row (`insbrok_commission_payments`) with who recorded it. With a chosen **"Paid into" bank account** the payment is also posted once to the ledger (money in the bank, receivable cleared), keyed on the payment so a retry cannot post twice; a bank account not linked to the ledger is refused before anything is recorded; a failed posting is queued for a person. **Without** a bank account nothing posts (older payments are not back-filled).
- Statuses on the invoice: `DRAFT`, `SENT`, `PARTIAL`, `PAID`, `CREDITED` (the web colour map follows the server's `PARTIAL`).

## 6. Credit notes (`InsBrokCreditNoteRules`, V1471; automatic on cancel in V1478)

- **Manual:** manage or admin; `POST /commission-invoices/{id}/credit-notes` with an amount (rands and cents, **including VAT**) and a **reason of 5 or more characters** that does not hold 13 digits in a row. The amount **cannot exceed what is still owing** (total − payments − earlier credits); a **draft** invoice cannot be credited.
- **Numbers** run per company: `IB-CN-00001…`. A credit note **cannot be changed or deleted** (database lock, error 23514).
- **VAT** is the invoice's own VAT share of the credit, to the cent; the last credit takes whatever VAT is left so credits never leave a cent over or short. **No tax rate is held here.**
- **Ledger:** the reverse of the invoice's entry (`Dr 4000 Revenue and 2100 VAT Output, Cr 1100 Receivable`) posted once with its own key; a missing account or failed posting is recorded for the accountant and the credit note still stands.
- **Status:** nothing left owing becomes `PAID` if anything was paid, otherwise `CREDITED`. **Money already received is never refunded here:** refunds stay with the accountant.
- **Credit on cancel** (0934, V1478, company setting **off by default**, admin): cancelling a policy raises a credit note for the **whole open balance** of each `SENT` or `PARTIAL` invoice of that policy, reason "Policy cancelled", through the same code as a manual credit note. Draft and fully paid invoices are skipped; any failure rolls back the whole cancel; the history gets a count only. Reinstating does not undo it.
- **Without** credit-on-cancel, cancelling still marks expected commission void and **flags the invoice for review**: `GET /commission-invoices-to-review` lists invoices whose policy is cancelled or lapsed, the Commission screen shows the flag, and the "Credit note" dialog can be **ready-filled** (0915) from it.

## 7. VAT setting (`InsBrokSettingsService`, V1373)

`insbrok_settings.vat_rate_pct`: **zero until an admin sets it**. New invoices take their VAT from it; existing invoices never change. The treatment is the brokerage's tax adviser's decision; the module makes no tax claim. The settings card also holds: client invoice on activation, adviser access, branch access (Clients screen), credit on cancel, and the renewal look-ahead.

## 8. Client fees (`InsBrokFeeService`, V1390)

A record of fees the brokerage charges clients. Fee type names are the company's own; the amount is typed by staff; **no price is supplied**. Status `CHARGED → PAID` or `WAIVED` (final; waiving needs a reason). **No invoice is raised, nothing is posted, commission is untouched.** Editable only while charged. A fee can sit on the client link when staff choose (see `IB_07`).

## 9. Policy splits and the adviser statement (V1473, V1477, 0925)

- A policy's commission can be **shared between 2 and 5 advisers** in **whole percents adding up to 100** (`apportion` rounds each share HALF_UP and gives the rounding remainder, positive or negative, to the first adviser so shares always add up). Admin only to set or remove; advisers must be users of the company. A policy with **no split** is credited to its client's adviser.
- **A split starts on a date** (V1477): each income line uses the split in force **on that line's own date** (commission: statement date; client commission paid: day recorded; fee: its date), so a change from a date **does not restate earlier months**. Existing splits apply from 2000-01-01 (the beginning). Past start dates are allowed (admin only, recorded). Saving replaces only the version that starts on that exact date; an empty list writes an "ended" marker; renewal copies every version.
- A split **only changes who the by-adviser income view credits.** Nothing is posted, nobody is paid, no invoice or expected commission changes.
- **Adviser statement** (`GET /adviser-statement?month=2026-12&adviserUserId=`): one adviser's share of the income recorded in a month, by policy, using the dated splits. It only adds up recorded amounts: **not a payslip or payout**, clawbacks are shown beside commission and not deducted. Someone who sees every client may open any adviser's statement and sees client names; **anyone else may open only their own, and it names policies by number and insurer but never a client.** Screen has a month picker and a CSV (named by month only, formula-safe).

## 10. Income report (`InsBrokIncomeService`, 0863, 0916)

Sums of what has been **recorded** over a date range (default 1 January to today, at most 10 years), grouped by **insurer, client, adviser or branch**: commission matched on insurer statements (less charge-back lines), unmatched insurer lines, commission paid on client invoices, fees charged/paid/waived, clawbacks in force, and expected commission against what was matched. **Income only:** no outgoings are recorded anywhere, so there is **no profit or margin figure**; nothing is posted; clawbacks sit beside commission and are not netted; nothing is calculated from a rate. **Admin or see-all only**, whatever the switches say.

## 11. Open money questions (owner or adviser)

Who is invoiced and whether the client commission invoice should stay on (BRK-01, decided "both, as two processes"); VAT treatment (BRK-02); cash settlement posting for older payments; refunds of money already received; any pro rata formula other than the days-left suggestion; insurer-side receivable in the ledger (not built). See `IB_13`.
