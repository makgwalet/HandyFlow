import { parseCsv } from "./statementImport.logic"

/**
 * Bank statement files that are not CSV (audit section 5: no OFX/QIF). Both are turned into the same table a CSV gives
 * (header row, then lines) so the column mapping, preview and import work unchanged. Pure.
 */

export interface StatementTable {
  table: string[][]
  format: "CSV" | "OFX" | "QIF"
  /** Things the person should know about how the file was read. */
  notes: string[]
  /** The accounts an OFX file holds when it holds more than one (otherwise empty); the person picks which one to import. */
  accounts?: OfxAccount[]
}

export interface OfxAccount { id: string; count: number }

export const OFX_HEADER = ["Date", "Description", "Reference", "Amount"]

/** The file's format by what is in it, not by its name. */
export function detectFormat(text: string): "CSV" | "OFX" | "QIF" {
  const head = text.replace(/^\uFEFF/, "").trimStart().slice(0, 600)
  if (/^OFXHEADER:/i.test(head) || /<OFX[\s>]/i.test(head) || /<STMTTRN>/i.test(text)) return "OFX"
  if (/^!Type:/im.test(head)) return "QIF"
  return "CSV"
}

// A bank may add milliseconds and a time zone in square brackets. The bracket form is not written out here: Tailwind reads it as a class name
// and the build then fails on the CSS it makes from it (see tailwindSafeSource.test.ts).
/** "20261015", "20261015120000", or the same with a time zone after it → "2026-10-15"; null when it is not a date. */
export function ofxDate(raw: string): string | null {
  const m = /^(\d{4})(\d{2})(\d{2})/.exec(raw.trim())
  if (!m) return null
  const [, y, mo, d] = m
  const month = Number(mo), day = Number(d)
  if (month < 1 || month > 12 || day < 1 || day > 31) return null
  return `${y}-${mo}-${d}`
}

function ofxValue(block: string, tag: string): string {
  // SGML (OFX 1.x) has no closing tags: the value runs to the next "<" or the end of the line. XML (2.x) has closers.
  const m = new RegExp(`<${tag}>([^<\\r\\n]*)`, "i").exec(block)
  return m ? m[1].trim() : ""
}

function decodeEntities(s: string): string {
  return s.replace(/&amp;/gi, "&").replace(/&lt;/gi, "<").replace(/&gt;/gi, ">").replace(/&quot;/gi, '"').replace(/&apos;/gi, "'")
}

/** The statements inside an OFX file, one per account. A file with no statement wrapper counts as one unnamed account. */
function ofxSections(text: string): { id: string; blocks: string[] }[] {
  const parts = text.split(/<(?:CC)?STMTRS>/i)
  const blocksOf = (t: string) => t.split(/<STMTTRN>/i).slice(1).map(b => b.split(/<\/STMTTRN>/i)[0])
  if (parts.length < 2) return [{ id: "", blocks: blocksOf(text) }]
  return parts.slice(1).map(sec => ({ id: ofxValue(sec, "ACCTID"), blocks: blocksOf(sec) }))
}

/**
 * Reads an OFX file. When it holds statements for several accounts, nothing is imported until one is chosen
 * ({@code account}): lines from two accounts must never land in one bank account.
 */
export function parseOfx(text: string, account?: string): StatementTable {
  const notes: string[] = []
  const sections = ofxSections(text)
  const accounts = sections.length > 1 ? sections.map(sec => ({ id: sec.id, count: sec.blocks.length })) : undefined
  let chosen = sections
  if (accounts) {
    const pick = account === undefined ? undefined : sections.filter(sec => sec.id === account)
    if (!pick || pick.length === 0) {
      notes.push(`This file holds ${sections.length} accounts. Choose which one to import; nothing is read until you do`)
      return { table: [OFX_HEADER], format: "OFX", notes, accounts }
    }
    chosen = pick
  }
  const blocks = chosen.flatMap(sec => sec.blocks)
  const rows: string[][] = [OFX_HEADER]
  let skipped = 0
  for (const b of blocks) {
    const date = ofxDate(ofxValue(b, "DTPOSTED"))
    const amount = ofxValue(b, "TRNAMT")
    if (!date || amount === "") { skipped++; continue }
    const name = decodeEntities(ofxValue(b, "NAME")), memo = decodeEntities(ofxValue(b, "MEMO"))
    const description = name && memo && memo !== name ? `${name} ${memo}` : name || memo
    rows.push([date, description, ofxValue(b, "CHECKNUM") || ofxValue(b, "FITID"), amount])
  }
  if (skipped > 0) notes.push(`${skipped} transaction${skipped === 1 ? "" : "s"} in the file had no readable date or amount and ${skipped === 1 ? "was" : "were"} left out`)
  if (blocks.length === 0) notes.push("No transactions were found in this OFX file")
  return { table: rows, format: "OFX", notes, accounts }
}

interface QifRecord { date?: string; amount?: string; payee?: string; memo?: string; number?: string }

function qifRecords(text: string): QifRecord[] {
  const out: QifRecord[] = []
  let cur: QifRecord = {}
  for (const line of text.replace(/^\uFEFF/, "").split(/\r?\n/)) {
    if (line.startsWith("!") || line === "") continue
    if (line.startsWith("^")) { if (Object.keys(cur).length) out.push(cur); cur = {}; continue }
    const code = line[0], value = line.slice(1).trim()
    if (code === "D") cur.date = value
    else if (code === "T" || code === "U") cur.amount ??= value
    else if (code === "P") cur.payee = value
    else if (code === "M") cur.memo = value
    else if (code === "N") cur.number = value
  }
  if (Object.keys(cur).length) out.push(cur)
  return out
}

/** Splits "15/10/2026", "10/15/26", "3/4'26", "2026-10-15" into numbers; null if it is none of those. */
function dateParts(raw: string): number[] | null {
  const s = raw.replace(/'/g, "/").replace(/\s+/g, "")
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s.split("-").map(Number)
  const m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{2}|\d{4})$/.exec(s)
  return m ? [Number(m[1]), Number(m[2]), Number(m[3])] : null
}

export type DateOrder = "DMY" | "MDY" | "AMBIGUOUS"

/** Whether the file's dates are day-first or month-first, judged from every date in it. */
export function qifDateOrder(dates: string[]): DateOrder {
  let dayFirst = false, monthFirst = false
  for (const d of dates) {
    const p = dateParts(d)
    if (!p || p[0] > 31) continue
    if (p[0] > 12) dayFirst = true
    if (p[1] > 12) monthFirst = true
  }
  if (dayFirst && !monthFirst) return "DMY"
  if (monthFirst && !dayFirst) return "MDY"
  return "AMBIGUOUS"
}

function qifIso(raw: string, order: DateOrder): string | null {
  const p = dateParts(raw)
  if (!p) return null
  let y: number, mo: number, d: number
  if (p[0] > 31) [y, mo, d] = p
  else {
    const [a, b, yy] = p
    y = yy < 100 ? 2000 + yy : yy
    if (order === "MDY") { mo = a; d = b } else { d = a; mo = b }
  }
  if (mo < 1 || mo > 12 || d < 1 || d > 31) return null
  return `${y}-${String(mo).padStart(2, "0")}-${String(d).padStart(2, "0")}`
}

export function parseQif(text: string): StatementTable {
  const notes: string[] = []
  const records = qifRecords(text)
  const order = qifDateOrder(records.map(r => r.date ?? ""))
  if (order === "AMBIGUOUS") notes.push("The dates in this QIF file could be day/month or month/day. They were read as day/month (South African style); check the preview")
  const rows: string[][] = [OFX_HEADER]
  let skipped = 0
  for (const r of records) {
    const date = r.date ? qifIso(r.date, order) : null
    if (!date || !r.amount) { skipped++; continue }
    const description = r.payee && r.memo && r.memo !== r.payee ? `${r.payee} ${r.memo}` : r.payee || r.memo || ""
    rows.push([date, description, r.number ?? "", r.amount])
  }
  if (skipped > 0) notes.push(`${skipped} transaction${skipped === 1 ? "" : "s"} in the file had no readable date or amount and ${skipped === 1 ? "was" : "were"} left out`)
  if (records.length === 0) notes.push("No transactions were found in this QIF file")
  return { table: rows, format: "QIF", notes }
}

/** Reads a statement file of any supported format into a table. */
export function readStatement(text: string, account?: string): StatementTable {
  const format = detectFormat(text)
  if (format === "OFX") return parseOfx(text, account)
  if (format === "QIF") return parseQif(text)
  return { table: parseCsv(text), format: "CSV", notes: [] }
}
