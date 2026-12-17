# POS account sales and tax invoice on request: audit and design (decisions OD-10 and OD-13)

Status: audit and design only. No code changed. Written 2026-12-17.
Nothing here is a tax or legal opinion. A till slip is not a tax invoice. A South African tax practitioner must approve the format and numbering before production use.

## 1. What the owner decided (2026-12-17)

**Account sales (OD-10).** They go through CRM and Invoicing. Identify the customer, check credit, complete the sale, Invoicing creates the invoice, and the invoice reference is attached to the sale. Payment and balance sync back through integration. No anonymous account sales. A credit override needs approval and a reason. POS keeps no second receivable. Refunds and credit notes flow through the financial modules. A retry must never create a second invoice.

**Receipts and tax invoices (OD-13).** A numbered till slip for every sale. A tax invoice on request, made through Invoicing, linked to the slip and never duplicated.

## 2. What exists today

| Question | Today | Where |
|---|---|---|
| What does an ACCOUNT sale do? | It is stored with method ACCOUNT and nothing else. No invoice, no receivable, no customer check. | `PosService.processSale`, `PosSaleRules` |
| Does it reach the ledger? | **No.** Account sales never join a shift ("nothing is paid at the till"), and the ledger journal covers only sales in a shift. The revenue of an account sale is in no journal at all. | `PosCashUpRules.joinsSession`, `attemptSessionJournal` |
| Is a customer required? | No. `customerId` is optional for every method, including ACCOUNT. Since 0701 a chosen customer is checked to exist and a blocked customer is warned about. | `PosSaleRules.validate`, `processSale` |
| Credit checking | **CRM has no credit limit.** The only credit limit in the platform is on Fuel's own customer account, with a hold flag, used by Fuel orders. | `FuelCustomerAccount`, `FuelOrderService` |
| Can POS ask Invoicing for an invoice? | `InvoicingFacade.createDraftInvoice(tenant, DraftInvoice)` creates an invoice in **DRAFT** only; it never issues. Several modules (Fuel, Earthmoving, Bookings, Projects, Creative) already use it. | `InvoicingFacade` |
| Idempotency of that call | **None.** The facade takes no key. Fuel solves this itself: it claims the source row first, creates the invoice outside a transaction, then links the result, and records an "invoice made but not linked, do not invoice again" state. | `FuelTabInvoicingService` |
| Issuing the invoice | Not on the facade. A person issues the draft in Invoicing (some tenants have an approval step). | `InvoiceService.issueInvoice`, approvals |
| Payment and balance sync | Invoicing events exist (`InvoicePaymentRecordedEvent`, credit notes) and `findInvoiceSummaries` gives what is paid and credited. POS does not listen or read. | `invoicing` events, `InvoicingFacade` |
| Refund of an account sale | Allowed as a sale refund; exchange of an account sale is refused. A refund of an account sale does not touch any invoice, because none exists. | `processRefund`, `processExchange` |
| Tax invoice on request | Not built. Receipts are till slips with the sale number. Invoicing has document and tax-document check code. | `ReceiptResponse`, `TaxDocumentCheckController` |
| Receipt numbering | Transaction numbers `POS-000123` come from a per-tenant allocator. They are the "numbered till slip". | `PosNumberAllocator` |

## 3. Findings

1. **Account sales are a silent hole.** A sale on account produces revenue that is in no invoice and no journal. This exists today for any business using ACCOUNT. It is the most important finding here, and it is separate from whatever is built next. The Ledger check from 0706 puts account sales under "not in any shift" (money not in the ledger), so the hole is at least visible; a dedicated count would make it clearer (see slice A0).
2. **There is nowhere to check credit.** The decision says "check credit", but CRM holds no credit limit or terms. Fuel has them for its own accounts. Building the check means choosing a home for credit terms (CRM, as the single customer record) or reading Fuel's account where one exists. That is an owner decision (Q8).
3. **The invoice call is not safe to repeat.** A retry after a timeout could create two draft invoices. POS must use the same claim, create, link pattern as Fuel: record the intent on the sale first, create once, store the invoice id, and show a "made but not linked" state that blocks a second attempt.
4. **The invoice is only a draft.** POS cannot issue it. Until someone issues it in Invoicing, the debt is not a receivable in the ledger. Whether POS may ask for issue, or leaves it to Invoicing, is a decision (Q9). The safe default is draft only, as every other module does.
5. **No sync back.** POS would show the invoice number but not whether it was paid. Reading `findInvoiceSummaries` on demand (when a person views the sale) needs no event wiring and keeps POS from holding a second receivable.
6. **Refunds on account sales.** A refund of an invoiced sale must become a credit note in Invoicing, not a cash movement. Until that exists, refunds of account sales should be refused once an invoice is linked, with a message pointing to Invoicing.
7. **Tax invoice on request** can reuse the same call: a sale paid at the till (cash, card, EFT) asks Invoicing for a document for a named customer, linked to the sale, once. It must be created as already paid, so it does not appear as owing. Invoicing's facade has no "already paid invoice" or receipt call, so this needs an Invoicing change or a second step (create draft, then record payment) that has to be reviewed with the accountant (Q10).
8. **VAT on the invoice** comes from Invoicing's own rules (company setting plus catalogue class). The POS sale must therefore carry lines whose rate agrees, which links this work to the tax model audit (T1). Without T1 the POS sale and the invoice can disagree on VAT.
9. **Wording.** The till slip must not say "tax invoice". Whether the slip shows the VAT number and amounts is a practitioner decision.

## 4. Proposed slices (each independently testable; off by default)

**A0: say it plainly (no behaviour change). BUILT in 0731.**
Count account sales by day on the Ledger check ("sold on account, no invoice recorded") so the hole is shown as its own line, not mixed into "not in any shift".

**A1: require a customer for account sales (server, setting `requireCustomerForAccount`, default off). BUILT in 0731.**
When on, an ACCOUNT sale without a chosen customer is refused, and a blocked customer is refused for ACCOUNT. Other methods unchanged. The till already has the customer picker.

**A2: invoice link on the sale (server). BUILT in 0732.**
Nullable columns on the sale: `invoice_id`, `invoice_number`, `invoice_state` (NONE, CLAIMED, CREATED, FAILED, NOT_LINKED). No behaviour change; nothing reads them yet.

**A3: raise the draft invoice (server, setting `invoiceAccountSales`, default off). BUILT in 0733 (server only; split sales with an account leg are not invoiced; the till sees nothing yet).**
After an ACCOUNT sale is stored, claim, create a DRAFT invoice through the facade (lines from the sale at the sale's stored VAT rates), link it. Not transactional with the sale; a failed invoice never undoes the sale; it shows on a manager list and can be retried; an invoice made but not linked is never made again. Idempotent by the claim.

**A4: show the invoice and what is owed (server and till). PARTLY BUILT in 0734: the manager list and retry screen. Not built: the invoice number on the sale view, and status, paid and credited read from Invoicing.**
Sale view shows the invoice number and, read on demand, status, paid and credited from Invoicing. POS stores no balance.

**A5: credit check (needs Q8).** Warn or block by the chosen rule, with a manager override that needs a permission and a reason, audited.

**A6: refunds of invoiced account sales.** Refused with a pointer to Invoicing until a credit-note call exists on the facade (an Invoicing change).

**D1: tax invoice on request (needs Q10).** A "Request tax invoice" action on a completed sale, once per sale, with the customer's details from CRM; linked and never duplicated; same claim pattern as A3.

## 5. What stays out of POS

POS does not own receivables, credit terms, invoice numbering, payment allocation or credit notes. It records which invoice belongs to a sale and asks Invoicing and CRM for the rest.

## 6. Questions

- **Q8:** Where do credit limit and terms live for general customers: add them to CRM, or read Fuel's account where one exists, or no credit check yet (only "customer required, not blocked")? Default: no credit check yet; A1 and A3 first.
- **Q9:** May POS ask Invoicing to issue the invoice, or leave it as a draft for a person? Default: draft only.
- **Q10:** How should a paid-at-the-till tax invoice be raised: an Invoicing change to create an invoice already marked paid, or draft then record the payment? Default: wait; decide with the accountant.
- **Q11:** Existing account sales with no invoice: should a one-off report list them so an accountant can raise invoices (this ties to the catch-up in OD-16)? Default: yes, list only (A0), no automatic invoicing.

## 7. Order

A0, then A1, A2, A3, A4. A5 after Q8. A6 and D1 need Invoicing changes and wait.

## 8. Not verified

Read from the code only; nothing was run. I did not confirm whether issuing a draft needs an approval on every tenant, nor how Invoicing records payment for a document made by another module.

**A4 (finished in 0765):** a read of one sale's invoice from Invoicing on request (number, status, paid, credited, owing), shown from the sale list for managers. POS stores no balance. A5 still waits on Q8; A6 and D1 still need Invoicing changes.
