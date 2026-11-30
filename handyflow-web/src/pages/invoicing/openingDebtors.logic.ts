// Reads a CSV of opening debtors and shapes it for the import. The server does the real checking.
export interface OpeningRow { line: number; customer: string; invoiceNumber: string; invoiceDate: string; dueDate: string; amount: string }
export interface OpeningLine { line: number; customer: string; invoiceNumber: string; invoiceDate: string | null; dueDate: string | null; amount: number | null; problem: string | null }
export interface OpeningPreview { lines: OpeningLine[]; problems: number; total: number; canImport: boolean }

export const MAX_ROWS = 2000

/** Splits CSV text into cells. Handles quotes, doubled quotes, and comma or semicolon separators. */
export function parseCsv(text: string): string[][] {
  const t = text.replace(/^﻿/, "")
  const first = t.split(/\r?\n/)[0] ?? ""
  const sep = (first.match(/;/g) ?? []).length > (first.match(/,/g) ?? []).length ? ";" : ","
  const rows: string[][] = []
  let row: string[] = [], cell = "", q = false
  for (let i = 0; i < t.length; i++) {
    const ch = t[i]
    if (q) {
      if (ch === '"' && t[i + 1] === '"') { cell += '"'; i++ }
      else if (ch === '"') q = false
      else cell += ch
    } else if (ch === '"') q = true
    else if (ch === sep) { row.push(cell); cell = "" }
    else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && t[i + 1] === "\n") i++
      row.push(cell); cell = ""
      if (row.some(c => c.trim() !== "")) rows.push(row)
      row = []
    } else cell += ch
  }
  row.push(cell)
  if (row.some(c => c.trim() !== "")) rows.push(row)
  return rows
}

const NAMES: Record<keyof Omit<OpeningRow, "line">, string[]> = {
  customer: ["customer", "customer name", "client", "name", "debtor"],
  invoiceNumber: ["invoice number", "invoice no", "invoice", "number", "reference", "document number"],
  invoiceDate: ["invoice date", "date", "issue date"],
  dueDate: ["due date", "due"],
  amount: ["amount outstanding", "outstanding", "balance", "amount", "amount due"],
}

/** Rows from CSV text, or an error when the header lacks a needed column. */
export function toRows(text: string): { rows: OpeningRow[]; error: string | null } {
  const all = parseCsv(text)
  if (all.length === 0) return { rows: [], error: "The file is empty" }
  const head = all[0].map(h => h.trim().toLowerCase())
  const col = (k: keyof typeof NAMES) => head.findIndex(h => NAMES[k].includes(h))
  const idx = { customer: col("customer"), invoiceNumber: col("invoiceNumber"), invoiceDate: col("invoiceDate"), dueDate: col("dueDate"), amount: col("amount") }
  const missing = (["customer", "invoiceNumber", "invoiceDate", "amount"] as const).filter(k => idx[k] < 0)
  if (missing.length) return { rows: [], error: "Missing column: " + missing.map(k => NAMES[k][0]).join(", ") + ". The first row must be the column names." }
  const rows = all.slice(1).map((r, i) => ({
    line: i + 2,
    customer: (r[idx.customer] ?? "").trim(), invoiceNumber: (r[idx.invoiceNumber] ?? "").trim(),
    invoiceDate: (r[idx.invoiceDate] ?? "").trim(), dueDate: idx.dueDate < 0 ? "" : (r[idx.dueDate] ?? "").trim(),
    amount: (r[idx.amount] ?? "").trim(),
  }))
  if (rows.length === 0) return { rows: [], error: "The file has no rows below the column names" }
  if (rows.length > MAX_ROWS) return { rows: [], error: `Import at most ${MAX_ROWS} invoices at a time` }
  return { rows, error: null }
}

export function readPreview(d: unknown): OpeningPreview | null {
  const p = d as Partial<OpeningPreview> | null | undefined
  if (!p || !Array.isArray(p.lines)) return null
  return { lines: p.lines as OpeningLine[], problems: Number(p.problems ?? 0), total: Number(p.total ?? 0), canImport: !!p.canImport }
}
