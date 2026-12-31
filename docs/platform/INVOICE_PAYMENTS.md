# Payments on invoices: Bookkeeping, Training Provider, Warehousing

## What was wrong

The invoice was posted to debtors (1100). The payment was only added to a total on the invoice and never posted. So debtors stayed too high and the bank too low.

## What happens now

| What happens | Debit | Credit | Date | Key |
|---|---|---|---|---|
| Payment received | the bank account that received it | 1100 | day received | `<module>:payment-received:<payment>` |
| Payment reversed | 1100 | the same bank account | the day it is reversed | `<module>:payment-reversed:<payment>` |

- Each payment is a row: `bk_invoice_payments`, `trainprov_invoice_payments`, `whse_invoice_payments`. The code is in one place, `InvoicePayments`.
- The same request twice is one payment.
- **No bank account chosen:** the window warns, the payment is saved, and it is in Accounting, Posting problems. **Post again** at the payment asks for the account and posts it.
- **Reversal:** needs the billing right and a reason. Above the limit it waits until a second person approves. If nobody else in the company has the right, the same person may approve, and the audit trail records that.
- A reversal is refused while today is in a closed period. A payment that never reached the ledger is reversed without a journal, and its posting problem is closed.
- Only a sent or approved invoice can be paid, and not more than is outstanding.

| Module | Record and see | Reverse and approve |
|---|---|---|
| Bookkeeping | BOOKKEEPING_BILLING or BOOKKEEPING_ADMIN | the same |
| Training Provider | TRAININGPROVIDER_ADMIN | the same |
| Warehousing | WAREHOUSING_MANAGE or WAREHOUSING_ADMIN | WAREHOUSING_BILLING_APPROVE |

## Settings

| Setting | Meaning | As delivered |
|---|---|---|
| `PAYMENTS_POST_MODULES` | modules whose new payments are posted, for example `bookkeeping,trainingprovider,warehousing` | empty: none |
| `PAYMENTS_REVERSAL_SECOND_PERSON_ABOVE` | a reversal above this many rand needs a second person | 0: every reversal |

A payment remembers whether its module was switched on. One that was recorded before that is never posted later, because the company may have booked it by hand.

## History

`PAYMENTS_NOT_POSTED.sql` reads only. It shows the wrong debtors balance for each company, looks for money that was already booked by hand, and proposes a correcting journal. A bookkeeper captures it in Accounting and a second person posts it.

Bookkeeping and Training Provider post an invoice when it is generated, before it is sent. So debtors there includes drafts.

## Undo

Take the module out of `PAYMENTS_POST_MODULES` and restart. Payments are still kept, and nothing more is posted. The database steps are in V1555.

## Collections Agency: waits for a decision

Nothing changed here. Example: R10 000 collected, 10% commission, 15% VAT.

Today, when the money is paid over to the client, the ledger gets: debit 1100 R1 150, credit 4000 R1 000, credit 2100 R150. The commission of R1 000 is always kept back, so the client receives R9 000. But the invoice still says that the client owes R1 150.

**Case A. The commission is kept back.** When it is moved from the trust bank account to the business bank account:

| | Debit | Credit |
|---|---:|---:|
| Business bank | 1 000 | |
| 1100 Debtors | | 1 000 |

R150 VAT stays in debtors and the client must still pay it. If the VAT is kept back too, the client receives R8 850 and the entry is R1 150.

**Case B. The client gets everything and pays the invoice separately.**

| | Debit | Credit |
|---|---:|---:|
| Business bank | 1 150 | |
| 1100 Debtors | | 1 150 |

The code cannot do case B today: a remittance always takes the commission off.
