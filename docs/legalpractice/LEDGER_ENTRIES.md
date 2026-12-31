# Legal Practice: what an invoice does to the firm's books

## The fault

An invoice of R1 000 + R150 VAT, issued and paid, on the code before V1554:

| Account | Issued | Paid | Should be after payment |
|---|---:|---:|---:|
| Bank | 0 | 0 | 1 150 |
| 1100 Debtors | 0 | 1 150 | 0 |
| 4000 Income | 0 | -1 150 | -1 000 |
| 2100 VAT output | 0 | 0 | -150 |

Since V1553 the VAT part went to 2100 on payment for companies with "VAT in every module" on. The rest of the fault was the same.

## The entries now

| What happens | Debit | Credit | Date | Key |
|---|---|---|---|---|
| Invoice sent | 1100 total | 4000 net, 2100 VAT | invoice date | `legalpractice:invoice-issued:<invoice>` |
| Client pays | the bank account that received it | 1100 | day received | `legalpractice:payment-received:<payment>` |
| Money drawn from trust | the business bank account | 1100 | day of the transfer | `legalpractice:trust-transfer:<trust transaction>` |
| Written off | 5230 what is left | 1100 | day written off | `legalpractice:invoice-written-off:<invoice>` |

- The key is the record itself, so an entry is made once.
- An entry is made after the invoice or payment is saved. If it cannot be made (an account is missing or not linked, the period is closed), it is in Accounting, Posting problems. After fixing the cause, press **Post what is missing** under Legal Practice, Invoices, Ledger. An entry that a person reversed, or whose problem a person closed, is not made again.
- A write-off does not change the VAT. Claiming VAT back on a bad debt is a question for the tax adviser.
- Money in trust is not in these books. How trust bank and trust creditors should appear is still to be decided.

## The switch, for each company

Legal Practice, Invoices, Ledger (administrators). `lp_posting_changes` keeps every change with who and when; the last row counts.

| Rule | Meaning |
|---|---|
| no row (`OLD`) | the old entry when paid. Every company starts here, so nothing changes until it is switched on |
| `ISSUE` | the entries above |
| `NONE` | nothing is posted. This is the way back; `OLD` cannot be chosen |

Each issued invoice keeps the rule it used in `lp_invoices.posting_rule`.

- Switching on takes over the sent invoices without any payment, and those sent while the rule was `NONE`. They have no old entry, so nothing is counted twice.
- An invoice that was already paid (partly) under the old rule keeps `OLD`. Its later payments are stored but not posted. It is in the report below.
- Old entries that had failed are closed in Posting problems, so that nobody retries them.

## Payments

`lp_invoice_payments` has a row for each payment: day, bank account, method, reference, amount, request key. `POST /invoices/{id}/record-payment` needs the day and an idempotency key. It also needs the bank account when the company has Accounting and has one to choose. A payment above what is outstanding is refused, and so is the firm's trust account.

V1554 fills the table from the old journals only when it is certain: no money came from trust, the invoice number exists once in the firm, and the journals add up to exactly what was paid. Those rows have source `LEDGER` and no bank account.

## Past entries

`LEGAL_WRONG_ENTRIES.sql` reads only. It shows for each company what is wrong, and the journal that would correct it. HandyFlow does not post it. The bookkeeper captures it in Accounting as a journal, and Accounting asks a second person to post it.

## Payroll Bureau

A payment's journal now has the payment's own id as key and the day it was paid as date. The payment window never asked for the bank account, so its payments were never posted; it asks now. A payment without one, or a missing account, is a posting problem and no longer only a line in the log. Query 6 of the report lists the payments that are missing.

## Undo

Switch the company to **Off**. Do not go back to the version before V1554 while a company is on: that code posts the old way for every payment. The database steps are in the comment of V1554.
