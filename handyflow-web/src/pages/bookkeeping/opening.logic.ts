// Take-on: read a pasted or uploaded trial balance into rows for the server to check. No amount is adjusted and nothing is balanced here.
export type TbRow = { code: string; debit: number; credit: number }
export type Parsed = { rows: TbRow[]; problems: string[] }
export type Line = { code: string; debit: number; credit: number }
export type CheckResult = { lines: Line[]; totalDebit: number; totalCredit: number; difference: number; zeroRowsSkipped: number; problems: string[] }
export type Preview = { result: CheckResult; alreadyExists: boolean }

/** A South African export may use "1 234,50", "1,234.50", "R1234.5", "(250.00)" or "250.00-". Returns null when it cannot be read with confidence. */
export function parseAmount(raw: string): number | null {
  let s = (raw ?? "").replace(/[ \s]/g, "")
  if (s === "") return 0
  let neg = false
  if (/^\(.*\)$/.test(s)) { neg = true; s = s.slice(1, -1) }
  if (s.startsWith("-")) { neg = !neg; s = s.slice(1) }
  if (s.endsWith("-")) { neg = !neg; s = s.slice(0, -1) }
  s = s.replace(/^(zar|r)/i, "")
  if (!/^[0-9.,]+$/.test(s) || !/[0-9]/.test(s)) return null
  const dot = s.lastIndexOf("."), comma = s.lastIndexOf(",")
  if (dot >= 0 && comma >= 0) { const dec = dot > comma ? "." : ","; const other = dec === "." ? "," : "."; s = s.split(other).join("").replace(dec, ".") }
  else if (comma >= 0) { s = (s.split(",").length === 2 && /,\d{1,2}$/.test(s)) ? s.replace(",", ".") : s.split(",").join("") }
  else if (dot >= 0 && s.split(".").length > 2) s = s.split(".").join("")
  const dec = s.split(".")[1]
  if (dec && dec.length > 2) return null
  const n = Number(s)
  if (!Number.isFinite(n)) return null
  return neg ? -n : n
}

export function splitLine(line: string, delim: string): string[] {
  const out: string[] = []
  let cur = "", quoted = false
  for (let i = 0; i < line.length; i++) {
    const ch = line[i]
    if (ch === '"') { if (quoted && line[i + 1] === '"') { cur += '"'; i++ } else quoted = !quoted }
    else if (ch === delim && !quoted) { out.push(cur); cur = "" }
    else cur += ch
  }
  out.push(cur)
  return out.map(c => c.trim())
}

/**
 * Columns are found by their headings when there are any (code, debit, credit, or a single balance), otherwise by how many there are:
 * 2 = code, balance; 3 = code, debit, credit; 4 or more = code, name, debit, credit. A single balance column reads positive as debit and negative as credit.
 */
/** Tab, then semicolon, then comma, judged from the first line. */
export const detectDelimiter = (first: string) => (first.includes("\t") ? "\t" : first.includes(";") ? ";" : ",")

export function parseTrialBalance(text: string): Parsed {
  const problems: string[] = []
  const lines = (text ?? "").split(/\r?\n/).map((l, i) => ({ l, n: i + 1 })).filter(x => x.l.trim() !== "")
  if (lines.length === 0) return { rows: [], problems: ["Paste or upload the trial balance first."] }
  const first = lines[0].l
  const delim = detectDelimiter(first)
  const cells = lines.map(x => ({ n: x.n, c: splitLine(x.l, delim) }))
  const head = cells[0].c.length >= 2 && cells[0].c.slice(1).every(c => c !== "" && parseAmount(c) === null) ? cells[0].c.map(c => c.toLowerCase()) : null
  const body = head ? cells.slice(1) : cells
  let iCode = 0, iDebit = -1, iCredit = -1, iBal = -1
  if (head) {
    iCode = head.findIndex(h => /code|acc(ount)?\s*(no|number|#)|^account$/.test(h)); if (iCode < 0) iCode = 0
    iDebit = head.findIndex(h => /debit|^dr$/.test(h)); iCredit = head.findIndex(h => /credit|^cr$/.test(h))
    if (iDebit < 0 && iCredit < 0) iBal = head.findIndex((h, i) => i !== iCode && /balance|amount|total/.test(h))
  }
  const width = Math.max(...body.map(r => r.c.length), 0)
  if (iDebit < 0 && iCredit < 0 && iBal < 0) {
    if (width <= 2) iBal = 1
    else if (width === 3) { iDebit = 1; iCredit = 2 }
    else { iDebit = width - 2; iCredit = width - 1 }
  }
  const rows: TbRow[] = []
  for (const r of body) {
    const code = (r.c[iCode] ?? "").trim()
    if (iBal >= 0) {
      const v = parseAmount(r.c[iBal] ?? "")
      if (v === null) { problems.push(`Line ${r.n}: could not read the amount "${r.c[iBal]}".`); continue }
      rows.push({ code, debit: v > 0 ? v : 0, credit: v < 0 ? -v : 0 })
    } else {
      const d = parseAmount(r.c[iDebit] ?? ""), c = parseAmount(r.c[iCredit] ?? "")
      if (d === null || c === null) { problems.push(`Line ${r.n}: could not read the amounts "${r.c[iDebit] ?? ""}" and "${r.c[iCredit] ?? ""}".`); continue }
      rows.push({ code, debit: d, credit: c })
    }
  }
  if (rows.length === 0 && problems.length === 0) problems.push("No rows were found.")
  return { rows, problems }
}

export function isReady(p: Preview | null | undefined): boolean {
  return !!p && !p.alreadyExists && p.result.problems.length === 0 && p.result.lines.length > 0 && Math.abs(p.result.difference) < 0.005
}

export function openingBody(date: string, description: string, rows: TbRow[]) {
  return { date, description: description.trim() || null, rows }
}
