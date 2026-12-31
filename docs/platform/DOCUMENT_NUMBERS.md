# Invoice and credit note numbers

A company gives each of its invoices a number, and each number once. The rule holds in two places: the code takes the number from one counter for the company, and the database refuses the second row with the same number.

## Where a number comes from

`TenantNumberingFacade.next(tenant, series, code)` adds one to the company's counter (`tenant_number_sequences`) and writes `{company code}-{code}-{5 digits}`, for example `ACME-RAI-00013`. Two people at the same moment get two numbers.

| Module | Series | Looked like | Looks like | What was wrong |
|---|---|---|---|---|
| Recruitment Agency | `RECRUITMENTAGENCY_INVOICE` | `RAI00012` | `ACME-RAI-00013` | a counter for each client, so two clients both got `RAI00001` |
| Payroll Bureau | `PAYROLLBUREAU_FEENOTE` | `PFN00012` | `ACME-PFN-00013` | the same |
| Collections Agency | `COLLECTIONSAGENCY_INVOICE` | `CI00012` | `ACME-CI-00013` | the same; here the database had a key already, so the first remittance of a second client failed |
| Warehousing (V1552) | `WAREHOUSING_INVOICE` | `WHI00012` | `ACME-WHI-00013` | the same as Collections Agency: the first invoice of a second client failed |
| Legal Practice | `LEGALPRACTICE_INVOICE` | `INV-2026-00012` | `ACME-LPINV-00013` | counted the invoices and added one, so two people at once got the same. `LPINV`, because `INV` is the company's general invoicing |
| Insurance Brokerage | `IB_INV` | `IB-CI-00012` | the same | one counter for the company already; only the key was missing |
| Property | tax invoice and credit note | `TI-2026-00012` | the same | the same |

A number that was taken and not used (the invoice failed afterwards) leaves a gap. A gap is not a repeat.

## What to tell customers

Invoices that exist keep their number. The new series starts above the highest number that the company used, so a client whose last invoice was `RAI00003` can get `ACME-RAI-00041` next. A text to use:

> From today our invoice numbers run in one series for all our clients and start with our company code. Your next invoice number will therefore be higher than you expect. No invoices are missing.

## Repeats from before

`NUMBER_REPEATS.sql` lists them. V1551 changes no invoice. The oldest of each keeps its place in the key; the later ones are marked `number_repeated` and stay out of it. A new invoice cannot use either number again.

A tax adviser decides what happens to the marked ones. Nothing is done until then. The options:

| | What happens | For | Against |
|---|---|---|---|
| A. Leave them | Both keep the number. The records tell them apart by client and date | No client sees a change, no bookkeeping | Two tax invoices of one supplier keep the same number for good |
| B. Credit and issue again | A credit note for the later one, and a new invoice with a new number | A clean record of what happened, in the books too | Work for each invoice; the client must replace a document it may have claimed VAT on; a paid invoice needs its payment moved |
| C. Correct the number | The same invoice gets a new number, with a note of the old one, and is sent again | No change in the books | Changes an issued document. Only if the adviser agrees that this is allowed for these |
| D. Only drafts get a new number | An invoice that was never sent takes the next number; the sent ones follow A, B or C | Nobody outside has seen it | Does not settle the sent ones |

Questions for the adviser: which option for invoices that were sent, does it differ when the client has claimed the VAT or when no VAT was charged, and must anything be reported for periods that have been filed.

To put a settled one back in the key: `UPDATE reca_invoices SET number_repeated = FALSE WHERE id = '...'`. The database refuses it while the number is still used twice.

## Release

1. The code with V1550. Every new number is then unique.
2. Afterwards V1551, the keys. In the other order, an agency with two clients gets an error on the second one's invoice until the code is there.

Undo: drop the keys (the statements are in V1551). The code stays.

## Other numbers that count and add one

| Where | Before | Now |
|---|---|---|
| Pay corrections `COR-0001` | a key, but of two people at once one got an error | one at a time in a company |
| Internal audit cases | the same | the same repair; still without gaps, because a missing case number raises questions |
| Warehouse counts `CC-00001` | the same | the same repair |
| Event guests, ticket number | safe: the event is locked while guests are added, guests are never deleted, key on event and number | left as it is |
| Tender snapshots, version | safe: key on tender and version; a clash gives a clear message to try again | left as it is |
| Payroll bank file, sequence | safe: a key and a clear message | left as it is |
| Versions of documents, lines and steps | each has a key inside its own record | left as it is |

## Payments and statements

Payments are linked to the invoice by its id, not by its number. Nothing in Recruitment, Payroll or Legal looks an invoice up by number. The ledger and the bank lines carry the number as text, so before this change `PFN00001` on a bank line could mean two clients.

## The test that keeps it so

`NumberKeysTest` reads the migrations and fails when a company table has an invoice or credit note number without a unique key on company and number. A condition such as "not cancelled" is not accepted, because a cancelled invoice keeps its number. A column that only copies the number of another record is named in `NumberKeys.NOT_ITS_OWN` with the reason.
