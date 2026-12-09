// Bank statements arrive with different columns, date styles and debit/credit layouts. This reads one, lets the person confirm which column is which,
// and writes the plain Date, Description, Reference, Amount file the importer already accepts, so its checks, duplicate counting and file hash all still apply.
// No bank's layout is assumed: columns are found by heading and always shown for confirmation.
import { detectDelimiter, parseAmount, splitLine } from "./opening.logic"

export type DateFormat = "DMY" | "MDY" | "YMD"
export type Mapping = { date: number; description: number; reference: number; amount: number; debit: number; credit: number; dateFormat: DateFormat }
export type Analysis = { headers: string[]; rows: { line: number; cells: string[] }[]; guess: Mapping; warnings: string[] }
export type MappedLine = { line: number; date: string; description: string; reference: string; amount: number }
export type Mapped = { lines: MappedLine[]; problems: string[]; skippedSummaryRows: number }

const MONTHS = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
const iso = (y: number, m: number, d: number): string | null => {
  const t = new Date(Date.UTC(y, m - 1, d))
  return t.getUTCFullYear() === y && t.getUTCMonth() === m - 1 && t.getUTCDate() === d ? `${String(y).padStart(4, "0")}-${String(m).padStart(2, "0")}-${String(d).padStart(2, "0")}` : null
}

/** A time of day after the date ("2026/03/01 00:00:00") is ignored. Returns an ISO date or null. */
export function parseDateAs(raw: string, fmt: DateFormat): string | null {
  let s = (raw ?? "").trim()
  if (s === "") return null
  s = s.replace(/[T\s]+\d{1,2}:\d{2}(:\d{2})?.*$/, "").trim()
  let m = /^(\d{1,2})[ \-/.]([A-Za-z]{3})[A-Za-z]*[ \-/.,]+(\d{4})$/.exec(s)
  if (m) { const mo = MONTHS.indexOf(m[2].toLowerCase()); return mo < 0 ? null : iso(+m[3], mo + 1, +m[1]) }
  m = /^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$/.exec(s) ?? /^(\d{4})(\d{2})(\d{2})$/.exec(s)
  if (m) return iso(+m[1], +m[2], +m[3])
  m = /^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$/.exec(s)
  if (m) return fmt === "MDY" ? iso(+m[3], +m[1], +m[2]) : fmt === "DMY" ? iso(+m[3], +m[2], +m[1]) : null
  return null
}

/** Day first unless the samples prove month first. Samples that could be either leave it day first with a warning. */
export function detectDateFormat(samples: string[]): { format: DateFormat; ambiguous: boolean } {
  let dayFirst = false, monthFirst = false, sawNumeric = false
  for (const raw of samples) {
    const s = (raw ?? "").trim().replace(/[T\s]+\d{1,2}:\d{2}.*$/, "")
    if (/^\d{4}[-/.]\d{1,2}[-/.]\d{1,2}$|^\d{8}$/.test(s)) return { format: "YMD", ambiguous: false }
    const m = /^(\d{1,2})[-/.](\d{1,2})[-/.]\d{4}$/.exec(s)
    if (!m) continue
    sawNumeric = true
    if (+m[1] > 12) dayFirst = true
    if (+m[2] > 12) monthFirst = true
  }
  if (monthFirst && !dayFirst) return { format: "MDY", ambiguous: false }
  if (dayFirst && !monthFirst) return { format: "DMY", ambiguous: false }
  return { format: "DMY", ambiguous: sawNumeric && !dayFirst && !monthFirst }
}

const isDateish = (s: string) => parseDateAs(s, "DMY") !== null || parseDateAs(s, "MDY") !== null
const find = (h: string[], re: RegExp, not: number[] = []) => h.findIndex((x, i) => re.test(x) && !not.includes(i))

export function analyse(text: string): Analysis {
  const raw = (text ?? "").replace(/^﻿/, "").split(/\r?\n/).map((l, i) => ({ l, n: i + 1 })).filter(x => x.l.trim() !== "")
  const warnings: string[] = []
  if (raw.length === 0) return { headers: [], rows: [], guess: { date: -1, description: -1, reference: -1, amount: -1, debit: -1, credit: -1, dateFormat: "DMY" }, warnings: ["The file is empty."] }
  const delim = detectDelimiter(raw[0].l.includes("\t") || raw[0].l.includes(";") ? raw[0].l : raw.find(x => x.l.includes(",") )?.l ?? raw[0].l)
  const cells = raw.map(x => ({ line: x.n, cells: splitLine(x.l, delim) }))
  // The heading is the first line that names a date column and an amount-like column; lines above it (account details) are ignored.
  let h = cells.findIndex(r => r.cells.length >= 3 && r.cells.some(c => /date/i.test(c)) && r.cells.some(c => /amount|debit|credit|value|money/i.test(c)))
  const headers = h >= 0 ? cells[h].cells : []
  const body = cells.slice(h >= 0 ? h + 1 : 0)
  const hl = headers.map(c => c.toLowerCase())
  const guess: Mapping = { date: -1, description: -1, reference: -1, amount: -1, debit: -1, credit: -1, dateFormat: "DMY" }
  if (h >= 0) {
    guess.date = find(hl, /^(transaction\s*|posting\s*|value\s*)?date$/); if (guess.date < 0) guess.date = find(hl, /date/)
    guess.debit = find(hl, /debit|money out|paid out|withdraw|^dr$/)
    guess.credit = find(hl, /credit|money in|paid in|deposit|^cr$/)
    guess.amount = guess.debit < 0 && guess.credit < 0 ? find(hl, /^amount|^value$|net amount|^amt/) : -1
    guess.reference = find(hl, /ref/)
    guess.description = find(hl, /desc|narrat|detail|particular|payee|memo|transaction$/, [guess.reference])
  } else {
    const first = body[0]?.cells ?? []
    guess.date = first.findIndex(isDateish)
    const nums = first.map((c, i) => (c !== "" && parseAmount(c) !== null && !isDateish(c) ? i : -1)).filter(i => i >= 0)
    guess.amount = nums.length ? nums[nums.length - 1] : -1
    guess.description = first.findIndex((c, i) => i !== guess.date && i !== guess.amount && c !== "" && parseAmount(c) === null)
    warnings.push("No heading row was found, so the columns were guessed from the first line. Check each one below.")
  }
  const sample = guess.date >= 0 ? body.slice(0, 200).map(r => r.cells[guess.date] ?? "") : []
  const df = detectDateFormat(sample)
  guess.dateFormat = df.format
  if (df.ambiguous) warnings.push("Dates such as 03/04/2026 could be 3 April or 4 March. They are read day first; check the preview.")
  return { headers, rows: body.map(r => ({ line: r.line, cells: r.cells })), guess, warnings }
}

const cell = (c: string[], i: number) => (i >= 0 ? (c[i] ?? "").trim() : "")

/**
 * Turns the rows into lines. With a debit and a credit column the amount is credit less debit (a debit written with a minus sign is still money out).
 * A row with no date that reads like a balance or total line is skipped and counted; any other row that cannot be read is named and stops the import.
 */
export function mapRows(a: Analysis, m: Mapping): Mapped {
  const problems: string[] = [], lines: MappedLine[] = []
  let skipped = 0
  if (m.date < 0) problems.push("Choose the date column.")
  if (m.description < 0) problems.push("Choose the description column.")
  if (m.amount < 0 && m.debit < 0 && m.credit < 0) problems.push("Choose the amount column, or the debit and credit columns.")
  if (problems.length) return { lines, problems, skippedSummaryRows: 0 }
  for (const r of a.rows) {
    const d = cell(r.cells, m.date), desc = cell(r.cells, m.description)
    const blank = r.cells.every(c => c.trim() === "")
    if (blank) continue
    if (d === "") {
      if (/balance|total|brought forward|carried forward/i.test(r.cells.join(" "))) { skipped++; continue }
      problems.push(`Line ${r.line}: no date.`); continue
    }
    const date = parseDateAs(d, m.dateFormat)
    if (date === null) { problems.push(`Line ${r.line}: "${d.slice(0, 30)}" is not a date in the chosen style.`); continue }
    let amount: number | null
    if (m.amount >= 0) {
      amount = parseAmount(cell(r.cells, m.amount))
      if (amount === null) { problems.push(`Line ${r.line}: "${cell(r.cells, m.amount).slice(0, 30)}" is not an amount.`); continue }
    } else {
      const dr = parseAmount(cell(r.cells, m.debit)), cr = parseAmount(cell(r.cells, m.credit))
      if (dr === null || cr === null) { problems.push(`Line ${r.line}: the debit or credit is not an amount.`); continue }
      amount = Math.abs(cr) - Math.abs(dr)
      if (Math.abs(cr) > 0 && Math.abs(dr) > 0) { problems.push(`Line ${r.line}: has both a debit and a credit.`); continue }
    }
    lines.push({ line: r.line, date, description: desc, reference: cell(r.cells, m.reference), amount: Math.round(amount * 100) / 100 })
  }
  if (lines.length === 0 && problems.length === 0) problems.push("No statement lines were found.")
  return { lines, problems, skippedSummaryRows: skipped }
}

const q = (s: string) => `"${s.replace(/"/g, '""')}"`
export const toStandardCsv = (lines: MappedLine[]) =>
  ["Date,Description,Reference,Amount", ...lines.map(l => `${l.date},${q(l.description)},${q(l.reference)},${l.amount.toFixed(2)}`)].join("\n")

/** Text to base64 as UTF-8, which is what the importer reads. */
export function utf8ToBase64(s: string): string {
  const bytes = new TextEncoder().encode(s)
  let bin = ""
  bytes.forEach(b => { bin += String.fromCharCode(b) })
  return btoa(bin)
}
