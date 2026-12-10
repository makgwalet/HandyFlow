// Turns an export from an accounting package (saved as CSV or tab-separated text) into the plain lines the trial balance and journal imports read.
// It works from the column headings and lets the person confirm which column is which; it does not assume any one package's layout. Nothing here is sent anywhere.

export type Target = "TB" | "JOURNAL"
export type DateOrder = "ISO" | "DMY" | "MDY"

/** Splits delimited text into rows, honouring quoted fields (a quote inside quotes is doubled). The delimiter is tab, semicolon or comma, whichever the first line uses most. */
export function parseDelimited(text: string): { rows: string[][]; delimiter: string } {
  const src = text.replace(/^﻿/, "")
  const first = src.split(/\r?\n/).find(l => l.trim()) ?? ""
  const count = (c: string) => first.split(c).length - 1
  const delimiter = count("\t") > 0 ? "\t" : count(";") > count(",") ? ";" : ","
  const rows: string[][] = []
  let row: string[] = [], cell = "", quoted = false
  for (let i = 0; i < src.length; i++) {
    const ch = src[i]
    if (quoted) {
      if (ch === '"') { if (src[i + 1] === '"') { cell += '"'; i++ } else quoted = false } else cell += ch
    } else if (ch === '"') quoted = true
    else if (ch === delimiter) { row.push(cell); cell = "" }
    else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && src[i + 1] === "\n") i++
      row.push(cell); cell = ""
      if (row.some(c => c.trim() !== "")) rows.push(row)
      row = []
    } else cell += ch
  }
  row.push(cell)
  if (row.some(c => c.trim() !== "")) rows.push(row)
  return { rows, delimiter }
}

/** A number as people write it in exports: spaces and currency signs dropped, (1 234.50) and 1234.50- are negative, and either 1,234.50 or 1.234,50 or 1234,50 is read. Null when it is not a number; empty is zero. */
export function parseAmount(raw: string): number | null {
  let s = raw.trim()
  if (s === "") return 0
  let neg = false
  if (/^\(.*\)$/.test(s)) { neg = true; s = s.slice(1, -1) }
  s = s.replace(/[\s ]/g, "").replace(/^(R|ZAR|\$|€|£)/i, "")
  if (s.endsWith("-")) { neg = !neg; s = s.slice(0, -1) }
  if (s.startsWith("-")) { neg = !neg; s = s.slice(1) }
  if (s.startsWith("+")) s = s.slice(1)
  const lastDot = s.lastIndexOf("."), lastComma = s.lastIndexOf(",")
  if (lastDot >= 0 && lastComma >= 0) {
    s = lastComma > lastDot ? s.replace(/\./g, "").replace(",", ".") : s.replace(/,/g, "")
  } else if (lastComma >= 0) {
    const after = s.length - lastComma - 1
    s = after === 3 && s.indexOf(",") === lastComma ? s.replace(",", "") : after <= 2 && s.indexOf(",") === lastComma ? s.replace(",", ".") : s.replace(/,/g, "")
  }
  if (!/^\d+(\.\d+)?$/.test(s)) return null
  const n = Number(s)
  return neg ? -n : n
}

/** A date as YYYY-MM-DD, or null. ISO dates pass through; others are read in the chosen order. */
export function parseDate(raw: string, order: DateOrder): string | null {
  const s = raw.trim()
  let m = /^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})/.exec(s)
  let y: number, mo: number, d: number
  if (m) { y = +m[1]; mo = +m[2]; d = +m[3] }
  else {
    m = /^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})/.exec(s)
    if (!m) return null
    y = +m[3]
    if (order === "MDY") { mo = +m[1]; d = +m[2] } else { d = +m[1]; mo = +m[2] }
  }
  const dt = new Date(Date.UTC(y, mo - 1, d))
  if (dt.getUTCFullYear() !== y || dt.getUTCMonth() !== mo - 1 || dt.getUTCDate() !== d) return null
  return `${y}-${String(mo).padStart(2, "0")}-${String(d).padStart(2, "0")}`
}

export const FIELDS: Record<Target, { key: string; label: string; required: boolean }[]> = {
  TB: [{ key: "code", label: "Account code", required: true }, { key: "name", label: "Account name", required: true }, { key: "debit", label: "Debit", required: false }, { key: "credit", label: "Credit", required: false }, { key: "balance", label: "Balance (debit +, credit -)", required: false }],
  JOURNAL: [{ key: "entry", label: "Entry number", required: true }, { key: "date", label: "Date", required: true }, { key: "account", label: "Account", required: true }, { key: "description", label: "Description", required: false }, { key: "debit", label: "Debit", required: false }, { key: "credit", label: "Credit", required: false }, { key: "postedBy", label: "Posted by", required: false }],
}

const WORDS: Record<string, string[]> = {
  code: ["account code", "acc code", "accno", "account number", "account no", "acc no", "code", "number", "account #", "gl account", "gl code"],
  name: ["account name", "account description", "name", "description", "account", "title"],
  debit: ["debit", "debits", "dr", "debit amount"],
  credit: ["credit", "credits", "cr", "credit amount"],
  balance: ["balance", "closing balance", "amount", "net", "net amount", "ytd"],
  entry: ["entry no", "entry number", "entry", "journal no", "journal number", "journal", "reference", "ref", "document no", "transaction no", "batch"],
  date: ["date", "posting date", "posted date", "transaction date", "entry date"],
  account: ["account code", "account", "account number", "gl account", "account no", "code"],
  description: ["description", "narration", "memo", "details", "narrative"],
  postedBy: ["posted by", "user", "created by", "entered by", "operator", "username"],
}

/** Best guess of which column is which, from the headings. Each column is used at most once. Returns column index or -1 per field. */
export function guessMapping(target: Target, headers: string[]): Record<string, number> {
  const norm = headers.map(h => h.trim().toLowerCase())
  const used = new Set<number>()
  const out: Record<string, number> = {}
  for (const f of FIELDS[target]) {
    out[f.key] = -1
    for (const w of WORDS[f.key] ?? []) {
      const i = norm.findIndex((h, idx) => !used.has(idx) && h === w)
      if (i >= 0) { out[f.key] = i; used.add(i); break }
    }
  }
  return out
}

export interface Converted { text: string; lines: number; problems: string[]; preview: string[] }

/** Builds the import text (tab-separated, so commas in names are safe) from the rows and the chosen columns. Problems are listed with the line number in the file. */
export function convert(target: Target, rows: string[][], hasHeader: boolean, map: Record<string, number>, order: DateOrder): Converted {
  const problems: string[] = []
  const out: string[] = []
  const get = (r: string[], k: string) => (map[k] >= 0 ? (r[map[k]] ?? "").trim() : "")
  for (const f of FIELDS[target]) if (f.required && !(map[f.key] >= 0)) problems.push(`Choose the column for "${f.label}".`)
  if (target === "TB" && !(map.debit >= 0 && map.credit >= 0) && !(map.balance >= 0)) problems.push("Choose either the Debit and Credit columns or one Balance column.")
  if (problems.length) return { text: "", lines: 0, problems, preview: [] }
  const body = hasHeader ? rows.slice(1) : rows
  body.forEach((r, i) => {
    const at = `Line ${i + 1 + (hasHeader ? 1 : 0)}: `
    if (target === "TB") {
      const code = get(r, "code"), name = get(r, "name")
      if (!code && !name && r.every(c => !c.trim())) return
      if (!code) { problems.push(at + "the account code is empty."); return }
      let d = 0, c = 0
      if (map.debit >= 0 && map.credit >= 0) {
        const dd = parseAmount(get(r, "debit")), cc = parseAmount(get(r, "credit"))
        if (dd === null || cc === null) { problems.push(at + "an amount is not a number."); return }
        d = dd; c = cc
        if (d < 0) { c += -d; d = 0 }
        if (c < 0) { d += -c; c = 0 }
      } else {
        const b = parseAmount(get(r, "balance"))
        if (b === null) { problems.push(at + "the balance is not a number."); return }
        if (b >= 0) d = b; else c = -b
      }
      out.push([code, name || code, d ? d.toFixed(2) : "", c ? c.toFixed(2) : ""].join("\t"))
    } else {
      const entry = get(r, "entry"), acct = get(r, "account")
      if (!entry && !acct) return
      const date = parseDate(get(r, "date"), order)
      if (!entry) { problems.push(at + "the entry number is empty."); return }
      if (!date) { problems.push(at + "the date could not be read."); return }
      const dd = parseAmount(get(r, "debit")), cc = parseAmount(get(r, "credit"))
      if (dd === null || cc === null) { problems.push(at + "an amount is not a number."); return }
      let d = dd, c = cc
      if (d < 0) { c += -d; d = 0 }
      if (c < 0) { d += -c; c = 0 }
      out.push([entry, date, acct, get(r, "description"), d ? d.toFixed(2) : "", c ? c.toFixed(2) : "", get(r, "postedBy")].join("\t"))
    }
  })
  return { text: out.join("\n"), lines: out.length, problems: problems.slice(0, 20), preview: out.slice(0, 5) }
}
