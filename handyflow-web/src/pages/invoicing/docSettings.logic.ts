// src/pages/invoicing/docSettings.logic.ts
//
// Settings for new invoices, quotes and credit notes: how their numbers are written.
export interface NumberingRow {
  documentType: string; label: string; tenantCode: string | null; typeCode: string; prefixOverride: string | null
  padding: number; includeYear: boolean; lastUsed: number; next: number; preview: string
}

export const MAX_NUMBER = 999_999_999

export const isNumberingRows = (x: unknown): x is NumberingRow[] =>
  Array.isArray(x) && x.every(r => !!r && typeof r.documentType === "string" && typeof r.padding === "number" && typeof r.next === "number")

export const cleanTypeCode = (s: string) => s.trim().toUpperCase()
export const typeCodeProblem = (s: string): string | null => (/^[A-Z0-9]{1,6}$/.test(cleanTypeCode(s)) ? null : "The code must be 1 to 6 letters or digits, for example INV.")

/** The number as it will be written, the way the server writes it. */
export function previewNumber(row: Pick<NumberingRow, "tenantCode" | "prefixOverride">, typeCode: string, padding: number, includeYear: boolean, number: number, year: number): string {
  const prefix = row.prefixOverride ?? `${row.tenantCode || "CODE"}-${cleanTypeCode(typeCode) || "…"}`
  const n = String(Math.max(0, Math.trunc(number))).padStart(padding, "0")
  return includeYear ? `${prefix}-${year}-${n}` : `${prefix}-${n}`
}

/** Why the form cannot be saved, or null. `next` is what is typed; it can only be at or above the server's next number. */
export function numberingProblem(row: NumberingRow, typeCode: string, padding: number, next: number): string | null {
  const p = typeCodeProblem(typeCode)
  if (p) return p
  if (!Number.isInteger(padding) || padding < 3 || padding > 10) return "The number must have between 3 and 10 digits."
  if (!Number.isInteger(next) || next < 1) return "The next number must be a whole number, at least 1."
  if (next > MAX_NUMBER) return "The next number is too large."
  if (next < row.next) return `The next number cannot go back below ${row.next}, or numbers would be used twice.`
  if (String(next).length > padding) return "The next number has more digits than the number is padded to; allow more digits first."
  return null
}

/** True when anything differs from what is saved. */
export const numberingChanged = (row: NumberingRow, typeCode: string, padding: number, includeYear: boolean, next: number) =>
  cleanTypeCode(typeCode) !== row.typeCode || padding !== row.padding || includeYear !== row.includeYear || next !== row.next
