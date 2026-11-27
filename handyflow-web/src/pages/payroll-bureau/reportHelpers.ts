import type { ReportColumn, ReportParams } from "../../types/payReports.types"

const rand = new Intl.NumberFormat("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export function formatCell(col: ReportColumn, v: string | number | null | undefined): string {
  if (v === null || v === undefined || v === "") return ""
  switch (col.type) {
    case "money": return `R ${rand.format(Number(v))}`
    case "date": return new Date(`${v}T00:00:00`).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
    case "days": return Number(v).toFixed(1)
    default: return String(v)
  }
}

export const isNumericColumn = (c: ReportColumn) => c.type === "money" || c.type === "number" || c.type === "days"

/** The first of the month two months back to the last of this month, as the server defaults. */
export function defaultRange(today: Date): { from: string; to: string } {
  const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`
  return { from: iso(new Date(today.getFullYear(), today.getMonth() - 2, 1)), to: iso(new Date(today.getFullYear(), today.getMonth() + 1, 0)) }
}

export function paramsProblem(p: ReportParams, needsRange: boolean): string | null {
  if (!needsRange) return null
  if (!p.from || !p.to) return "Choose the first and last date."
  if (p.to < p.from) return "The last date cannot be before the first date."
  return null
}
