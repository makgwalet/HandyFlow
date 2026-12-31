# VAT on the invoices of every module

A company says once whether it is registered for VAT, from which day, and at what rate: Settings, Company VAT (`invoicing_vat_settings`). This page says how every module that bills follows it.

## How it works

- `shared.CompanyVat` answers "is this company registered on this day, and at what rate". Invoicing implements it, because Invoicing keeps the setting. No module depends on Invoicing for it.
- `shared.InvoiceVat` works out the VAT of an invoice, line by line: what is sold, the amount, the invoice date. It rounds each line half up to the cent, as Invoicing does.
- The day that counts is the invoice date. Registered from the 15th: an invoice of the 14th has no VAT, one of the 15th has.
- A person can lower a line to zero-rated or exempt, with a reason that stays on the invoice. Nobody can add VAT for a company that is not registered. The database refuses it too.
- The invoice keeps `vat_type` (STANDARD, ZERO_RATED, EXEMPT, NOT_REGISTERED, or MIXED when lines differ), `vat_rate` and `vat_reason`. Empty means: made before the company was switched on.
- The ledger gets the net amount on 4000 and the VAT on 2100. A void or credit note takes back the VAT of the invoice itself, not today's rate.
- "Tax invoice" is printed only when `vat_type` is STANDARD, ZERO_RATED or MIXED.

## Off until a company switches it on

Settings, Company VAT, "VAT in every module". The right is the same as for the setting: SETTINGS_MANAGE. It needs a VAT status that somebody saved and that has started. Without one, Invoicing treats a company as registered at 15%, and that guess must not reach other modules. Switching off lets new invoices go back to the old way; invoices that exist stay as they are.

Run `VAT_AFFECTED_COMPANIES.sql` first. It says for each company and module what would change.

An invoice date before the first saved status is refused, because the status on that day is not known.

## Who decided VAT before, and what each module bills

| Module | VAT before (and until the switch) | What it bills | Treatment now |
|---|---|---|---|
| Bookkeeping | always 0 | monthly retainer, or hours | standard |
| Training Provider | always 0 | delegates on a course | **open** |
| Warehousing | always 0 | storage; handling | storage **open**, handling standard. One open line keeps the whole invoice as it was |
| Collections Agency | always 0 | commission on a remittance | **open** |
| Recruitment Agency | a tick, 15%; placements always 15% from the screen | placement fee; temp hours | standard |
| Booking Agency | a tick, 15% | retainer, extra bookings, contacts, minutes, extra lines | standard |
| Payroll Bureau | a tick in the API, always 15% from the screen | fee for the run; fixed charges | standard |
| Legal Practice | always 15% | time, expenses, fixed fee | standard |
| Facilities | its own VAT setting and rate | retainer, or work orders; quotes | standard |
| Insurance Brokerage | its own rate, 0 until set | commission on a policy | **open** |
| Accountant | a tick, 15% | time, fixed fees, schedules | the tick stays and can only leave VAT out |
| Property | 15% on a commercial lease | rent, recoveries, owner's commission | the lease decides if VAT applies; the company's status and rate decide the rest |

Followed the company's setting already: Invoicing, Fuel, Bookings, Projects, Creative, Earthmoving, Compliance Services and, with its own switch, Point of Sale.

## Questions for the tax adviser

1. **Storage** by a warehouse: standard rate? Any storage that is not, for example goods that are in transit or for export?
2. **Commission of a collections agency**: standard rate? The commission is kept back from the money that is paid to the client. Is the VAT kept back with it, or paid separately? Today only the commission is kept back, so the VAT would stay owing on the invoice.
3. **Training fees**: standard rate, or exempt as an educational service? Does it depend on the provider's accreditation or on the course?
4. **Commission of an insurance broker**: standard rate? Is the brokerage or the insurer the one who makes the invoice?
5. **Legal Practice**: answered on 31 December 2026. Its VAT is posted when the invoice is sent, for companies that are switched on. See `docs/legalpractice/LEDGER_ENTRIES.md`.
6. **Expenses that a law firm pays for a client**: with VAT like the fee, or passed on without?

The answer to 1 to 4 is one setting, `VAT_TREATMENTS`, for example `WAREHOUSE_STORAGE=STANDARD,COLLECTIONS_COMMISSION=STANDARD,TRAINING=EXEMPT,INSURANCE_COMMISSION=STANDARD`. A wrong name stops the start of the application.

## Not changed

- Accountant keeps its own confirmation before it issues tax invoices (`acc_billing_settings`), and Facilities and Insurance keep their own VAT fields for companies that are not switched on. Remove these when every company is.
- Point of Sale follows the setting only with its own switch. The job card of Fleet prints 15%.
- Recruitment, Payroll Bureau, Collections, Insurance and Legal have no invoice PDF. The email of Recruitment and Payroll names the total only.

## Tests that keep it so

- `VatIsDecidedInOnePlaceTest` reads the source and fails when a module makes up VAT, asks for the platform's rate without being on the list, or adds an invoice table without a VAT type.
- `VatInEveryModuleIntegrationTest` asks each biller the same questions. A new biller goes on its list.
