// Export of issued invoices for an accounting package.
export type ExportFormat = "xero" | "sage" | "generic"
export const FORMATS: { value: ExportFormat; label: string }[] = [
  { value: "xero", label: "Xero (sales invoices import)" },
  { value: "sage", label: "Sage (customer invoices import)" },
  { value: "generic", label: "Plain CSV" },
]
export const MAX_DAYS = 366

const ISO = /^\d{4}-\d{2}-\d{2}$/
const day = (s: string) => Date.UTC(+s.slice(0, 4), +s.slice(5, 7) - 1, +s.slice(8, 10))

export function rangeError(from: string, to: string): string | null {
  if (!ISO.test(from) || !ISO.test(to)) return "Choose the first and last date."
  if (day(to) < day(from)) return "The last date is before the first."
  return (day(to) - day(from)) / 86_400_000 >= MAX_DAYS ? "Export at most one year at a time." : null
}

/** The previous calendar month, as [first, last] in yyyy-mm-dd, from today's date. */
export function lastMonth(today: Date): [string, string] {
  const first = new Date(Date.UTC(today.getFullYear(), today.getMonth() - 1, 1))
  const last = new Date(Date.UTC(today.getFullYear(), today.getMonth(), 0))
  return [first.toISOString().slice(0, 10), last.toISOString().slice(0, 10)]
}

export interface ExportRequest { format: ExportFormat; from: string; to: string; salesAccount?: string; taxStandard?: string; taxZero?: string }

/** The query for the export call; empty coding fields are left out so the server's defaults apply. */
export function exportParams(r: ExportRequest): Record<string, string> {
  const p: Record<string, string> = { format: r.format, from: r.from, to: r.to }
  for (const k of ["salesAccount", "taxStandard", "taxZero"] as const) {
    const v = (r[k] ?? "").trim()
    if (v) p[k] = v
  }
  return p
}

export const exportFileName = (r: ExportRequest) => `invoices-${r.format}-${r.from}-to-${r.to}.csv`
