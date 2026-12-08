import { todayIso } from "./localDate"
// SARS VAT Act s27 tax period categories. One list used by every client form.
export const VAT_CATEGORIES: { value: string; label: string }[] = [
  { value: "A", label: "A — Every 2 months (Jan, Mar, May, Jul, Sep, Nov)" },
  { value: "B", label: "B — Every 2 months (Feb, Apr, Jun, Aug, Oct, Dec)" },
  { value: "C", label: "C — Monthly" },
  { value: "D", label: "D — Every 6 months (Feb, Aug)" },
  { value: "E", label: "E — Yearly (year of assessment)" },
  { value: "F", label: "F — Every 4 months (Jun, Oct, Feb)" },
]

export const MONTHS = ["January","February","March","April","May","June","July","August","September","October","November","December"]

export interface ClientEditForm {
  tradingName: string; registeredName: string; registrationNumber: string
  taxReferenceNumber: string; vatNumber: string; vatCategory: string; yearEndMonth: number
  contactEmail: string; contactPhone: string; riskRating: string
  payeRegistered: boolean; provisionalTaxpayer: boolean
  addressStreet: string; addressSuburb: string; addressCity: string; addressProvince: string; addressPostalCode: string
}

export function formFromClient(c: any): ClientEditForm {
  return {
    tradingName: c.tradingName ?? "", registeredName: c.registeredName ?? "",
    registrationNumber: c.registrationNumber ?? "", taxReferenceNumber: c.taxReferenceNumber ?? "",
    vatNumber: c.vatNumber ?? "", vatCategory: c.vatCategory ?? "", yearEndMonth: c.yearEndMonth ?? 2,
    contactEmail: c.contactEmail ?? "", contactPhone: c.contactPhone ?? "", riskRating: c.riskRating ?? "LOW",
    payeRegistered: !!c.payeRegistered, provisionalTaxpayer: !!c.provisionalTaxpayer,
    addressStreet: c.addressStreet ?? "", addressSuburb: c.addressSuburb ?? "", addressCity: c.addressCity ?? "",
    addressProvince: c.addressProvince ?? "", addressPostalCode: c.addressPostalCode ?? "",
  }
}

/** Client-side checks that mirror the server, so people see the problem before saving. */
export function editProblems(f: ClientEditForm): string[] {
  const out: string[] = []
  if (!f.tradingName.trim()) out.push("Trading name is required.")
  const tax = f.taxReferenceNumber.replace(/[\s-]/g, "")
  if (tax && !/^\d{10}$/.test(tax)) out.push("Tax reference number must be 10 digits.")
  const vat = f.vatNumber.replace(/[\s-]/g, "")
  if (vat && !/^4\d{9}$/.test(vat)) out.push("VAT number must be 10 digits starting with 4.")
  if (f.vatCategory && !vat) out.push("A VAT category needs a VAT number.")
  if (f.contactEmail.trim() && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(f.contactEmail.trim())) out.push("Contact email is not a valid address.")
  return out
}

/** Only the fields that changed, so a stale form cannot overwrite someone else's edit. */
export function changedFields(orig: ClientEditForm, now: ClientEditForm): Partial<ClientEditForm> {
  const out: any = {}
  ;(Object.keys(now) as (keyof ClientEditForm)[]).forEach(k => { if (now[k] !== orig[k]) out[k] = now[k] })
  return out
}

export function tcsProblem(pin: string, expiry: string, today = todayIso()): string | null {
  if (!pin.trim() && !expiry) return null
  if (!pin.trim()) return "Enter the PIN together with its expiry date."
  if (!expiry) return "Enter the TCS PIN expiry date."
  if (expiry < today) return "The expiry date is in the past."
  return null
}
