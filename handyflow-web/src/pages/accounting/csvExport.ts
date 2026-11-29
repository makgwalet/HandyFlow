/** CSV export for the reports (audit section 4: no CSV or Excel export anywhere in the module). */

export type Cell = string | number | null | undefined

/**
 * One CSV cell. Quotes anything with a comma, quote or line break. A text cell that starts with = + - or @ would be run as a
 * formula by Excel, so it gets a leading apostrophe; numbers are written as they are (a negative amount is fine).
 */
export function csvCell(value: Cell): string {
  if (value === null || value === undefined) return ""
  if (typeof value === "number") return Number.isFinite(value) ? String(value) : ""
  let s = value
  if (/^[=+\-@\t\r]/.test(s)) s = "'" + s
  return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}

/** The rows as CSV text with Windows line endings and a byte-order mark so Excel reads the accents. */
export function toCsv(rows: Cell[][]): string {
  return "﻿" + rows.map(r => r.map(csvCell).join(",")).join("\r\n") + "\r\n"
}

/** A safe file name: letters, digits, dash and underscore only. */
export function fileName(base: string, extension = "csv"): string {
  const clean = base.replace(/[^A-Za-z0-9_-]+/g, "-").replace(/^-+|-+$/g, "") || "export"
  return `${clean}.${extension}`
}

/** Hands the text to the browser as a download. */
export function downloadCsv(name: string, rows: Cell[][]): void {
  const blob = new Blob([toCsv(rows)], { type: "text/csv;charset=utf-8" })
  const url = URL.createObjectURL(blob)
  const a = document.createElement("a")
  a.href = url
  a.download = fileName(name.replace(/\.csv$/i, ""))
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}
