// Money and date wording for the Property screens. One format everywhere: R12,345.67 (matches the PDFs, PR-D9).

export function money(n: number | string | null | undefined): string {
  if (n === null || n === undefined || n === "") return "—"
  const v = Number(n)
  if (!Number.isFinite(v)) return "—"
  const s = Math.abs(v).toLocaleString("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  return `${v < 0 ? "-" : ""}R${s}`
}

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

/** yyyy-mm-dd to "5 Dec 2026". Reads the three numbers, so the time zone cannot move the day. */
export function day(iso: string | null | undefined): string {
  if (!iso) return "—"
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso)
  if (!m) return "—"
  return `${Number(m[3])} ${MONTHS[Number(m[2]) - 1]} ${m[1]}`
}

/** Text typed into an amount box to a number, or null when it is not a positive amount. Accepts "1 234,50", "R1,234.50", "1234.5". */
export function parseAmount(text: string): number | null {
  let t = text.replace(/[R\s]/g, "")
  if (/,\d{1,2}$/.test(t) && !/\./.test(t)) t = t.replace(",", ".")
  t = t.replace(/,/g, "")
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return null
  const v = Number(t)
  return v > 0 ? Math.round(v * 100) / 100 : null
}

export const BUCKET_LABEL: Record<string, string> = {
  CURRENT: "Not yet due", D1_30: "1–30 days late", D31_60: "31–60 days late", D61_90: "61–90 days late", D90_PLUS: "Over 90 days late",
}

export const CHARGE_LABEL: Record<string, string> = {
  RENT: "Rent", DEPOSIT: "Deposit", WATER: "Water", ELECTRICITY: "Electricity", PARKING: "Parking", LEVY: "Levy", FEE: "Fee", OTHER: "Other",
}
export const CHARGE_TYPES = ["OTHER", "WATER", "ELECTRICITY", "PARKING", "LEVY", "FEE"]
