/**
 * Reads a bank's own statement export and turns it into the 4-5 column file the import accepts (audit section 2: the import
 * only took one exact layout). Banks differ in column names, in the delimiter, and in whether the amount is one signed
 * column or separate Debit and Credit columns. Pure.
 */

export interface Mapping {
  date: number; description: number; reference: number
  amount: number      // one signed column, or -1
  debit: number       // a column of money out, or -1
  credit: number      // a column of money in, or -1
  balance: number     // the bank's balance after the line, or -1
}

export const FIELDS: { key: keyof Mapping; label: string; optional: boolean }[] = [
  { key: "date", label: "Date", optional: false },
  { key: "description", label: "Description", optional: false },
  { key: "reference", label: "Reference", optional: true },
  { key: "amount", label: "Amount (signed)", optional: true },
  { key: "debit", label: "Money out (debit)", optional: true },
  { key: "credit", label: "Money in (credit)", optional: true },
  { key: "balance", label: "Balance", optional: true },
]

/** Splits CSV text into rows of cells. Handles quotes, doubled quotes, and a comma, semicolon or tab delimiter. */
export function parseCsv(text: string): string[][] {
  const clean = text.replace(/^\uFEFF/, "")
  const first = clean.split(/\r?\n/, 1)[0] ?? ""
  const delimiter = [";", "\t", ","].map(d => ({ d, n: first.split(d).length })).sort((a, b) => b.n - a.n)[0].d
  const rows: string[][] = []
  let row: string[] = [], cell = "", quoted = false
  for (let i = 0; i < clean.length; i++) {
    const c = clean[i]
    if (quoted) {
      if (c === '"' && clean[i + 1] === '"') { cell += '"'; i++ }
      else if (c === '"') quoted = false
      else cell += c
    } else if (c === '"') quoted = true
    else if (c === delimiter) { row.push(cell); cell = "" }
    else if (c === "\n" || c === "\r") {
      if (c === "\r" && clean[i + 1] === "\n") i++
      row.push(cell); cell = ""
      if (row.some(x => x.trim() !== "")) rows.push(row)
      row = []
    } else cell += c
  }
  row.push(cell)
  if (row.some(x => x.trim() !== "")) rows.push(row)
  return rows.map(r => r.map(x => x.trim()))
}

const ALIASES: Record<keyof Mapping, string[]> = {
  date: ["date", "transaction date", "trans date", "posting date", "value date", "txn date"],
  description: ["description", "details", "narrative", "transaction description", "particulars", "memo", "payee"],
  reference: ["reference", "ref", "reference number", "transaction reference", "cheque number"],
  amount: ["amount", "transaction amount", "value"],
  debit: ["debit", "debits", "money out", "withdrawal", "withdrawals", "paid out", "debit amount"],
  credit: ["credit", "credits", "money in", "deposit", "deposits", "paid in", "credit amount"],
  balance: ["balance", "running balance", "closing balance", "available balance"],
}

/** The column each field most likely is, by header name; -1 when no header matches. A column is used for one field only. */
export function detectColumns(headers: string[]): Mapping {
  const lower = headers.map(h => h.trim().toLowerCase())
  const taken = new Set<number>()
  const find = (key: keyof Mapping): number => {
    for (const alias of ALIASES[key]) {
      const i = lower.findIndex((h, idx) => h === alias && !taken.has(idx))
      if (i >= 0) { taken.add(i); return i }
    }
    return -1
  }
  const m: Mapping = { date: -1, description: -1, reference: -1, amount: -1, debit: -1, credit: -1, balance: -1 }
  for (const key of ["date", "description", "debit", "credit", "amount", "reference", "balance"] as (keyof Mapping)[]) m[key] = find(key)
  // A file with Debit and Credit columns has no single amount.
  if (m.debit >= 0 && m.credit >= 0) m.amount = -1
  return m
}

/** Why the mapping cannot be used, or null. */
export function mappingProblem(m: Mapping): string | null {
  if (m.date < 0) return "Choose the Date column"
  if (m.description < 0) return "Choose the Description column"
  if (m.amount < 0 && (m.debit < 0 || m.credit < 0)) return "Choose the Amount column, or both the Money out and Money in columns"
  const used = [m.date, m.description, m.reference, m.amount, m.debit, m.credit, m.balance].filter(i => i >= 0)
  if (new Set(used).size !== used.length) return "The same column is chosen for two different things"
  return null
}

/**
 * A money cell as a plain decimal string: "R 1 234,50", "1,234.50", "(50.00)", "50.00-" and "-50" are all read. Null for blank;
 * undefined when it is not a number.
 */
export function parseMoney(raw: string): string | null | undefined {
  let s = raw.trim()
  if (s === "") return null
  let negative = false
  if (/^\(.*\)$/.test(s)) { negative = true; s = s.slice(1, -1) }
  if (/-$/.test(s)) { negative = true; s = s.slice(0, -1) }
  if (/^-/.test(s)) { negative = true; s = s.slice(1) }
  s = s.replace(/^R/i, "").replace(/[\s\u00A0]/g, "")
  if (s === "") return undefined
  const lastComma = s.lastIndexOf(","), lastDot = s.lastIndexOf(".")
  if (lastComma > lastDot) {                                                  // 1.234,50 or 1234,50
    // "1,234" could be one thousand two hundred and thirty-four or 1.234: not guessed
    if (!/^\d{1,2}$/.test(s.slice(lastComma + 1))) return undefined
    s = s.replace(/\./g, "").replace(",", ".")
  }
  else s = s.replace(/,/g, "")                                                // 1,234.50
  if (!/^\d+(\.\d+)?$/.test(s)) return undefined
  const n = s.replace(/^0+(?=\d)/, "")
  return (negative && Number(n) !== 0 ? "-" : "") + n
}

export interface Prepared {
  rows: string[][]            // the standard rows, without header: date, description, reference, signed amount, [balance]
  problems: string[]          // rows that were left out, and why
  hasBalance: boolean
}

/** The file's rows in the layout the import takes. A row that cannot be read is left out and listed, never guessed at. */
export function prepare(table: string[][], m: Mapping, hasHeader = true): Prepared {
  const problems: string[] = []
  const rows: string[][] = []
  const start = hasHeader ? 1 : 0
  for (let i = start; i < table.length; i++) {
    const r = table[i]
    const cell = (idx: number) => (idx >= 0 && idx < r.length ? r[idx] : "")
    const label = `Row ${i + 1}`
    if (cell(m.date) === "") { problems.push(`${label}: no date`); continue }
    let amount: string | null | undefined
    if (m.amount >= 0) {
      amount = parseMoney(cell(m.amount))
    } else {
      const out = parseMoney(cell(m.debit)), inn = parseMoney(cell(m.credit))
      if (out === undefined || inn === undefined) amount = undefined
      else if (out && inn && Number(out) !== 0 && Number(inn) !== 0) { problems.push(`${label}: both money in and money out are filled in`); continue }
      else if (out && Number(out) !== 0) amount = Number(out) > 0 ? "-" + out : out.replace(/^-/, "")
      else if (inn && Number(inn) !== 0) amount = inn
      else amount = null
    }
    if (amount === undefined) { problems.push(`${label}: the amount is not a number`); continue }
    if (amount === null || Number(amount) === 0) { problems.push(`${label}: no amount`); continue }
    const out = [cell(m.date), cell(m.description), cell(m.reference), amount]
    if (m.balance >= 0) {
      const bal = parseMoney(cell(m.balance))
      out.push(bal === undefined || bal === null ? "" : bal)
    }
    rows.push(out)
  }
  return { rows, problems, hasBalance: m.balance >= 0 }
}

function csvField(v: string): string {
  return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v
}

/** The text the import endpoint takes: the standard header, then the prepared rows. */
export function toStandardCsv(p: Prepared): string {
  const header = p.hasBalance ? ["Date", "Description", "Reference", "Amount", "Balance"] : ["Date", "Description", "Reference", "Amount"]
  return [header, ...p.rows].map(r => r.map(csvField).join(",")).join("\r\n") + "\r\n"
}

/** UTF-8 text as base64, which is what the import takes. */
export function toBase64(text: string): string {
  const bytes = new TextEncoder().encode(text)
  let binary = ""
  for (const b of bytes) binary += String.fromCharCode(b)
  return btoa(binary)
}
