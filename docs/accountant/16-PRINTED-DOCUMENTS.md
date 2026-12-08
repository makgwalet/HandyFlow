# Accountant: printed documents

Every PDF the Accountant module prints, what each one must contain, and how they are built and checked. Written for patch 0381 (2026-12-07).

## 1. How they are built

| Piece | Where | What it does |
|---|---|---|
| Inputs | `application/internal/documents/AccDocModels` | Plain records (firm, client, items, payments, statement lines, trial-balance lines). No entities, no Spring |
| Rules | `AccDocRules` | Titles, status pills and watermarks, balances, ageing buckets, receipt numbers, letter sections, file names |
| Layout kit | `AccDocKit` | Page set-up, letterhead, title block, meta strip, cards, tables, totals, payment panel, watermark, running header and footer. Every value goes through `esc()` |
| Documents | `AccountantDocuments` | One pure method per document, returning a complete HTML page |
| Service | `AccountantDocumentService` | Loads the data, checks access, prints through the shared `HtmlPdfDocumentRenderer` (OpenHTMLtoPDF on PDFBox, LGPL) with the pass-through template `documents/accountant-document.html` |
| Endpoints | `AccountantDocumentController` (+ the existing fee-note and portal fee-note PDF endpoints) | Return the PDF with a readable file name, e.g. `FN-2026-0142 Lethabo Civils.pdf` |

There is no iText or OpenPDF in the module any more (`AccFeeNotePdfGenerator` was deleted). The layout uses CSS 2.1 and tables only, and the two embedded Liberation Sans weights, so it prints the same in OpenHTMLtoPDF as in a browser preview.

Branding comes from the company settings through `TenantFacade` (`identity`): logo (PNG, JPEG or GIF data URI, checked by `DocumentBranding`), the curated brand colour, bank details and payment terms. The practice's name, address, registration, VAT and practice numbers come from the accountant profile, falling back to the company settings.

## 2. The documents

| Document | Endpoint | Content |
|---|---|---|
| Invoice / Tax invoice / Fee note | `GET /fee-notes/{id}/pdf` (staff), `GET /portal/clients/{c}/fee-notes/{id}/pdf` (portal, not drafts) | Supplier and recipient cards, lines with date and practitioner, VAT, payments received, balance due, how to pay, terms |
| Tax invoice or credit note (recorded) | `GET /tax-documents/{id}/pdf` | Printed from the immutable record, with the supplier and recipient exactly as issued |
| Client statement | `GET /clients/{id}/statement/pdf?from=&to=` | Opening balance, fee notes and payments with a running balance, account summary, ageing, how to pay, remittance advice |
| Group statement | `GET /client-groups/{id}/statement/pdf` | Ageing for the group, a line per client, open fee notes per client, note that each fee note stays payable by its own client |
| Receipt | `GET /payments/{id}/receipt/pdf` | Number `FN-…-R1`, amount, method, reference, the fee note it was applied to, what is left; "not a tax invoice" |
| Engagement letter | `GET /letters/{id}/pdf` | The letter's frozen wording (a draft prints its current preview), numbered sections as headings, recorded acceptance, signature blocks for both sides |
| Trial balance | `GET /clients/{id}/trial-balance/pdf?periodYear=&periodMonth=` | Grouped by account type with subtotals; opening, debits, credits, closing Dr and Cr; balanced or not; prepared / reviewed / signed-off names and dates |

Every document has the practice letterhead, a running header from page 2, a footer with the registration numbers and "Page X of Y", and a faint watermark when it is not final (DRAFT, VOID, DECLINED, SUPERSEDED, ENDED; a trial balance of a year that is not signed off).

## 3. What a fee note is called

One supply must never carry two tax invoices. `AccDocRules.invoiceHeading`:

| Situation | Title |
|---|---|
| A tax invoice (TI-…) was already issued for this fee note | **Fee note**, with a line naming the tax invoice to use for VAT |
| VAT charged and the practice has confirmed its VAT registration (Billing settings) | **Tax invoice** (VAT Act s20(4)(a)) |
| Anything else | **Invoice**. If VAT was charged without a confirmed registration, the figure still prints and a warning is logged |
| A recorded tax invoice | **Tax invoice** |

A full tax invoice shows: the words "tax invoice"; the supplier's name, address and VAT number; the recipient's name, address and VAT number (when registered); the number and date of issue; a description of each service; the value, the VAT and the total. A credit note shows the words "credit note", both parties, its number and date, the tax invoice it reduces with that invoice's date, the reason, and the value and VAT credited (s21(3)). The tax practitioner's review of the `VAT_INVOICE` field list (decision register, item 4) still applies.

A fixed fee over time entries prints as one charge ("Professional fees as agreed") with the work it covers listed by time only, so the lines always add up to the total.

## 4. Other behaviour

- Sending a fee note now attaches its PDF (the email always said it was attached). If the PDF cannot be printed the email goes without it and the error is logged.
- The portal refuses to print a DRAFT fee note.
- Amounts are written `R 12 345.67` and dates `7 December 2026` (`DocumentFormat`), "today" is South African time.
- Documents are printed on request, not stored. Issued tax invoices and credit notes print from their immutable records, so a reprint shows what was issued.

## 5. Tests

`AccountantDocumentsTest` (19 tests) checks each document's required content, the title and status rules, ageing, escaping of everything a user can type, file names, and prints all eight documents through the real renderer and reads the text back with PDFBox (title, "Page 1 of", at most two pages). `AccDocFixtures` holds the invented sample data.

Run before merging: `mvn -pl platform test -Dtest=AccountantDocumentsTest,AccountantReadSplitTest`. The pure tests were run in the authoring environment; the renderer test needs Maven.

## 6. Not done

- Storing issued PDFs (needed once tax invoices are switched on and emailed).
- Emailing statements, receipts and tax invoices, and showing them in the portal.
- Branded email layout (logo, signature, Reply-To): see the module audit.
- A practice-number label per professional body (SAICA, SAIPA, SAIT): the profile has one free-text field.
