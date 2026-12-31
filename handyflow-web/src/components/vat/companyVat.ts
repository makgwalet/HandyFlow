// VAT on an invoice that a module makes. The company's own setting decides (Settings, Company VAT); a person can only lower a line to zero-rated or exempt, with a reason.
// Until the company's setting counts in every module, `on` is false, nothing is shown and the page keeps its old behaviour.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"

export interface CompanyVat { on: boolean; registered: boolean; ratePercent: number; statusSet: boolean; open: string[] }
export interface LowerVat { line: number | null; type: "ZERO_RATED" | "EXEMPT"; reason: string }
export interface VatShown { subtotal?: number | null; vatAmount?: number | null; vatType?: string | null; vatRate?: number | null }

const OFF: CompanyVat = { on: false, registered: false, ratePercent: 0, statusSet: false, open: [] }
export const percent = (n: number) => `${Number(n)}%`
const money = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n)

/** "R 99,99 + VAT 15% R 15,00", "Zero-rated", "Not registered for VAT". Null on an invoice made before the setting counted and without VAT. */
export function vatText(i: VatShown): string | null {
  if (i.vatType === "NOT_REGISTERED") return "No VAT: not registered"
  if (i.vatType === "ZERO_RATED") return "VAT, zero-rated"
  if (i.vatType === "EXEMPT") return "Exempt from VAT"
  if (!i.vatType && !(i.vatAmount && i.vatAmount > 0)) return null
  return `${money(i.subtotal ?? 0)} + VAT ${i.vatType && i.vatRate != null ? `${percent(i.vatRate)} ` : ""}${money(i.vatAmount ?? 0)}`
}

export function useCompanyVat(day?: string): CompanyVat {
  const [vat, setVat] = useState<CompanyVat>(OFF)
  useEffect(() => {
    let live = true
    void (async () => {
      try {
        const r = await apiClient.get("/api/v1/invoicing/vat-settings/all-modules", day ? { params: { on: day } } : undefined)
        const v = (r?.data?.data ?? r?.data) as CompanyVat | undefined
        if (live && v && typeof v.on === "boolean") setVat({ ...OFF, ...v })
      } catch { /* The server decides the VAT; without an answer the page shows what it always did. */ }
    })()
    return () => { live = false }
  }, [day])
  return vat
}
