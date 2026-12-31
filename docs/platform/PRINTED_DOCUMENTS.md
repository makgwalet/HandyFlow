# Printed documents: from iText to the shared templates

iText 7 has the AGPL licence: a business that offers software over a network must publish its own source code or buy a licence. HandyFlow does neither, so iText is gone. The shared engine is Thymeleaf (fills a template) and OpenHTMLtoPDF on PDFBox (prints it), free to use as a library (LGPL and Apache).

## The fifteen documents

| Name in the tests | Document | Class that used iText | Who approved |
|---|---|---|---|
| `clinic-medical-certificate` | Medical certificate | `ITextDocumentRenderer` | practitioner, then owner |
| `clinic-referral` | Referral letter | `ITextDocumentRenderer` | practitioner, then owner |
| `clinic-prescription` | Prescription | `ITextDocumentRenderer` | practitioner, then owner |
| `clinic-visit-summary` | Visit summary | `ITextDocumentRenderer` | practitioner, then owner |
| `clinic-consent-record` | Record of consent | `ITextDocumentRenderer` | practitioner, then owner |
| `clinic-letter` | Letter | `ITextDocumentRenderer` | practitioner, then owner |
| `clinic-lab-summary` | Lab result summary | `ClinicLabSummaryPdfService` | practitioner, then owner |
| `clinic-patient-invoice` | Patient invoice | `ClinicPatientInvoicePdfService` | owner |
| `clinic-claim-record` | Claim submission record | `ClinicClaimSubmissionPdfService` | owner |
| `clinic-statement` | Statement of account | `ClinicStatementOfAccountPdfService` | owner |
| `clinic-credit-note` | Credit note | `ClinicCreditNotePdfService` | owner |
| `crm-customer-profile` | Customer profile | `CustomerProfilePdfService` | owner |
| `crm-popia-export` | POPIA data subject export | `PopiaExportPdfService` | owner |
| `event-ticket` | Event ticket | `EventTicketPdfService` | owner |
| `event-close-out` | Event close-out pack | `EventCloseOutPdfService` | owner |

Security printed nothing with iText any more: `SecurityPdfBrandingHelper` was not used and is deleted. Capture only reads PDFs; it now reads them with PDFBox.

## The switch (removed)

While the documents waited for approval each had its own switch, `DOCUMENTS_NEW_LOOK`. It is gone with the old drawing code; take it out of `.env`. An issued clinical document is stored when it is issued and always read back from the store, so an old one never changes its look.

## What changed

**No word is removed or changed.** Each new document was compared, word for word, with what iText printed from the same data. What the reader sees that is new:

| Document | Change |
|---|---|
| Patient invoice, claim record, statement, credit note, lab summary, customer profile, POPIA export, close-out pack | "Page 1 of 1" at the foot |
| All with tables | The heading of a table is repeated on every page. The close-out pack did not do that |
| Credit note | The practice's logo, as on its other papers |
| Clinic account papers and lab summary | The colour the practice chose in Settings; teal when it chose none |
| Lab summary | A result **without** a flag was shown in red, like an abnormal one. It is now plain. H, L and other flags stay red |
| All | Letters that iText left out are printed: ṱ, ṋ, ḓ, ḽ and others |

Faults of the old ones that the new ones do not have:

- A visit summary, referral or prescription of three pages or more could not be made at all ("Cannot draw elements on already flushed pages").
- A logo that is damaged stopped every clinical document. Now the name is printed without it.
- A patient called Ṱhilivhali was printed as "hilivhali".

## How a new one is made

One template, `documents/record-document.html`, prints a `RecordDocument`: a heading and blocks (section, text, table, totals and so on). What a document says stands in `ClinicRecordPages`, `CrmRecordPages` and `EventRecordPages`, which know no PDF library. A clinical document keeps its `DocumentModel`; `HtmlDocumentRenderer` places it.

Two things to know when changing a template. `band`, `bor`, `shl` and the like are operators in the template language, so no property may have such a name. And the engine misses a style whose one-letter class name also occurs in another class of the same element: use whole words.

## Tests

- `resources/documents/old-words/*.txt` is what the iText version printed. A difference is a change of wording and needs approval first.
- `resources/documents/look/*.png` is page one. After an approved change of look, copy the picture from `target/look`.
- `RecordDocumentTest` prints more than 100 pages and shows the time.

Measured on a development container, real engine, first page to last: statement of 107 pages 3.1 s, claim record of 123 pages 3.4 s, POPIA export of 101 pages 2.6 s; iText took 1.1 to 1.6 s. With 256 MB of memory it still works and takes twice as long.

## iText cannot come back

`itext7-core` is out of `pom.xml`. The Maven enforcer rule `no-itext` stops the build when `com.itextpdf` appears, also when another library brings it, and `NoITextTest` stops an import. Check: `mvn dependency:tree -Dincludes=com.itextpdf` lists nothing.
