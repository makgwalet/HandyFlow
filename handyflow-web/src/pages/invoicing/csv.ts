// src/pages/invoicing/csv.ts
//
// CSV files for Excel and accounting packages: quoted where needed, CRLF lines, and cells that start like a formula are made safe.
export type Cell = string | number | null | undefined

/** One cell. Text that a spreadsheet would run as a formula (starts with = + - @ tab or CR) gets a leading apostrophe; numbers are written plainly. */
export function csvCell(v: Cell): string {
  if (v === null || v === undefined) return ""
  if (typeof v === "number") return Number.isFinite(v) ? String(Math.round(v * 100) / 100) : ""
  let s = String(v)
  if (/^[=+\-@\t\r]/.test(s)) s = "'" + s
  return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}

export function toCsv(headers: string[], rows: Cell[][]): string {
  return [headers, ...rows].map(r => r.map(csvCell).join(",")).join("\r\n") + "\r\n"
}

/** Saves the text as a file. The byte order mark lets Excel read accents correctly. */
export function downloadCsv(fileName: string, csv: string): void {
  const url = URL.createObjectURL(new Blob(["﻿", csv], { type: "text/csv;charset=utf-8" }))
  const a = document.createElement("a"); a.href = url; a.download = fileName; a.click()
  URL.revokeObjectURL(url)
}
