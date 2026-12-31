---
name: pdf-generation
description: Use this skill whenever generating, extending, or modifying a PDF document anywhere in the HandyFlow platform backend — invoices, quotes, payslips, incident reports, certificates, statements, or any new business document a module needs to export. Covers the shared HTML templates and print engine, tenant branding, South African currency/VAT formatting, and the existing reusable components. Read this before writing any new *PdfService / *PdfGenerator class.
---

# HandyFlow PDF Generation

## The one rule that matters most

**Never create a new PDF generator from scratch if an existing shared
component already covers what you need.** HandyFlow has 53+ PDF generator
classes today, most of them independently reinventing the same header/
footer/branding/totals-table logic. Every one you add without reusing what
exists makes the eventual consolidation (see "Known duplication" below)
larger. Before writing a line of PDF code:

1. Search for an existing generator producing a visually similar document
   (`find src/main/java -iname "*Pdf*.java"`).
2. Check whether `RecordDocument` or an existing template already covers it, see below.
3. Only write new layout code for what's genuinely new to your document.

## Library: the shared HTML engine. Never iText, no new OpenPDF

iText 7 is AGPL and must not come back; the build refuses it once the last old document is approved (`docs/platform/PRINTED_DOCUMENTS.md`). OpenPDF
(`com.lowagie.text.*`) draws some older documents and is being replaced module by module: do not start new work with it.

New documents go through `za.co.handyflow.platform.shared.document.DocumentRenderer` (Thymeleaf + OpenHTMLtoPDF):

- A record of facts (statement, register, export, summary): build a `RecordDocument` (heading and blocks) and print it with
  `printer.pdf(RecordDocument.TEMPLATE, page.model())`. No new template. `ClinicRecordPages`, `CrmRecordPages` and `EventRecordPages` are examples.
- An invoice, credit note or receipt: the templates `invoice`, `credit-note`, `statement`, `receipt` in `resources/documents`.
- Something with its own look: a new template on `documents/fragments.html`.

Keep what a document says in a pure class that takes finished values and has no repository, clock or PDF library, so it can be tested alone.
Fonts are embedded for you (Liberation Sans, Serif, Mono; they hold the letters of all South African languages).
CSS is 2.1: tables, not flex or grid. Do not name a property `band`, `bor` or `shl` (operators in the template language), and do not use one-letter class names.

## Tenant branding

`DocumentBranding.of(name, colour, logoUrl, footer, poweredBy)` with `TenantFacade.findTenantDetails` and `findBrandColor`. The logo is stored as a data
URI; the class accepts only a real PNG, JPEG or GIF, never fetches an address, and leaves a damaged one out. Never fail a document over a logo.

## Currency — South African Rand, and a real encoding trap

Use the manual format pattern already used consistently across the
codebase, **not** `NumberFormat.getInstance(new Locale("en", "ZA"))`:

```java
private String formatZar(BigDecimal value) {
    if (value == null) return "R 0.00";
    return "R " + String.format(java.util.Locale.US, "%,.2f",
            value.setScale(2, RoundingMode.HALF_UP));
}
```

**Why not the `en-ZA` locale formatter:** it changes with the Java version and puts a non-breaking space between thousands, so the same amount can print and compare differently.

## VAT — never hardcode the rate

`za.co.handyflow.platform.shared.VatRateProvider` is the single source of
truth for the standard rate (15%, since April 2018). It was created because
the rate used to be hardcoded independently in at least four places. Use it
for any VAT calculation; never write `0.15` or `15` as a literal in a new
PDF service.

## Document numbers — use the Tenant Numbering Engine

If your PDF needs a document number (invoice, fee note, work order, etc.),
generate it through `za.co.handyflow.platform.identity.TenantNumberingFacade`
(see `PLATFORM-ENGINES-PROGRESS.md`), not a bespoke `*NumberGenerator` class
calling `TenantSequenceService` directly. This is what actually keeps two
different document types from visibly colliding (e.g. two different
modules both producing "INV-00001") — see that file for the full writeup
and the list of default type codes already assigned.

## Section structure — the pattern nearly every generator follows

`InvoicePdfService.buildPdf(...)` is the fullest reference implementation.
Structure new documents the same way, only including the sections that
apply:

```
addHeader(...)          // full-bleed brand bar: logo/company left, doc type + number + date right
addAddressBlock(...)    // "From" (tenant) / "To" (customer) two-column block
addLineItemsTable(...)  // repeating-header table; see pagination note below
addTotalsBlock(...)     // subtotal / VAT / total, right-aligned
addPaymentAndTerms(...) // banking details, payment terms, notes — omit if not applicable
addFooter(...)          // small, right-aligned, muted: "Generated by X — <timestamp>"
```

## Multi-page tables

The heading row of a `RecordDocument.Table` (or of `table.lines` with a `thead`) repeats on every page and a row is never cut in two. Test with a document of 30 pages, not with 3 rows.

## REST endpoint convention

Reuse the pattern in `projects/api/PdfExportController.java` for exposing a
generated PDF — `ResponseEntity<byte[]>`, `MediaType.APPLICATION_PDF`,
`Content-Disposition: attachment`, no caching:

```java
private static ResponseEntity<byte[]> pdf(byte[] content, String filename) {
    return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate")
            .contentLength(content.length)
            .body(content);
}
```

Guard every export endpoint with `@PreAuthorize` on the relevant module
permission, same as `PdfExportController` does — a PDF endpoint is still an
authorization boundary, frontend visibility is not one.

## South African tax invoice requirements (when the document is a "Tax Invoice")

Per SARS requirements, any document labelled a tax invoice must show:
supplier's name, address and VAT registration number; the words "TAX
INVOICE"; a unique sequential invoice number and date; recipient's name and
address; a description, quantity and price for each line item; and VAT
charged shown separately from the VAT-exclusive amount (not just a single
inclusive total). `InvoicePdfService` already does this — use it as the
reference when building a new tax-invoice-style document (fee notes,
statements, POS receipts). This is general awareness of the requirement,
not tax advice — confirm specifics with the tenant's own accountant for
anything beyond standard formatting.

## Known duplication and gaps (don't silently re-introduce them)

- **53 PDF generator classes**, most with their own copy of header/logo/
  currency-formatting logic. Use the shared engine; do not add another copy of the header logic.
- **Missing documents by module** (from `HandyFlow_Complete_Gap_Analysis.md`,
  "PDF Generation" section) — check there before assuming a document type
  doesn't exist yet. Highest-value confirmed gaps: PO PDF (SCM — blocks
  supplier email send), IRP5 (HR — year-end legal requirement), SARS
  logbook (Fleet — data model already complete, just not packaged),
  Referral letter (Clinic — daily volume), Incident report (Security/
  Earthmoving).
