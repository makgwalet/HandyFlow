import { useCompanyVat, vatText, type VatShown } from "./companyVat"

/** The VAT of an invoice, in words, under its total. */
export function VatNote({ invoice }: { invoice: VatShown }) {
  const text = vatText(invoice)
  return text ? <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{text}</div> : null
}

/** Beside a module's own VAT fields, once they no longer count. */
export function OwnVatNote({ but }: { but?: string }) {
  const vat = useCompanyVat()
  return vat.on && !(but && vat.registered && vat.open.includes(but)) ? <div role="note" style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "4px 0 8px" }}>
    These VAT fields no longer count: new invoices follow the company's VAT setting under Settings, Company.</div> : null
}
