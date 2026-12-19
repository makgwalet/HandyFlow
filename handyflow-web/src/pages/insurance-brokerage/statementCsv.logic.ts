// Reads an insurer's commission statement from a CSV file. Staff choose which column is which. Nothing here sends anything:
// the lines are shown first, and the server checks them again.

export const MAX_UPLOAD_LINES = 500

/** Splits CSV text into rows of cells. Handles quoted cells, doubled quotes, a leading byte-order mark, and comma, semicolon or tab separators. */
export function parseCsv(text: string): string[][] {
  const t = text.replace(/^\uFEFF/, "")
  const firstLine = t.split(/\r?\n/, 1)[0] ?? ""
  const count = (c: string) => firstLine.split(c).length - 1
  const sep = count("\t") > 0 && count("\t") >= count(";") && count("\t") >= count(",") ? "\t" : count(";") > count(",") ? ";" : ","
  const rows: string[][] = []
  let row: string[] = [], cell = "", quoted = false
  for (let i = 0; i < t.length; i++) {
    const ch = t[i]
    if (quoted) {
      if (ch === '"') { if (t[i + 1] === '"') { cell += '"'; i++ } else quoted = false } else cell += ch
    } else if (ch === '"') quoted = true
    else if (ch === sep) { row.push(cell); cell = "" }
    else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && t[i + 1] === "\n") i++
      row.push(cell); cell = ""
      rows.push(row); row = []
    } else cell += ch
  }
  if (cell !== "" || row.length > 0) { row.push(cell); rows.push(row) }
  return rows.filter(r => r.some(c => c.trim() !== ""))
}

/** A money amount as written on a statement: "1 234,50", "R1,234.50", "(120.00)" for a charge back, or "-120". Null when it is not a number. */
export function parseAmount(raw: string): number | null {
  let s = raw.trim().replace(/^R\s*/i, "").replace(/\s/g, "").replace(/\u00A0/g, "")
  if (s === "") return null
  let negative = false
  if (/^\(.*\)$/.test(s)) { negative = true; s = s.slice(1, -1) }
  if (s.startsWith("-")) { negative = !negative; s = s.slice(1) } else if (s.startsWith("+")) s = s.slice(1)
  if (s.endsWith("-")) { negative = !negative; s = s.slice(0, -1) }
  const lastComma = s.lastIndexOf(","), lastDot = s.lastIndexOf(".")
  if (lastComma > -1 && lastDot > -1) {
    s = lastComma > lastDot ? s.replace(/\./g, "").replace(",", ".") : s.replace(/,/g, "")
  } else if (lastComma > -1) {
    s = /,\d{1,2}$/.test(s) && s.split(",").length === 2 ? s.replace(",", ".") : s.replace(/,/g, "")
  }
  if (!/^\d+(\.\d+)?$/.test(s)) return null
  const n = Number(s)
  if (!Number.isFinite(n)) return null
  const v = Math.round(n * 100) / 100
  return negative ? -v : v
}

export interface Mapping { policy: number; description: number; amount: number }
export const NO_COLUMN = -1

/** A first guess at the columns from the header words. Staff can change it. */
export function guessColumns(header: string[]): Mapping {
  const find = (re: RegExp) => header.findIndex(h => re.test(h.trim().toLowerCase()))
  return {
    policy: find(/polic|contract|certificate/),
    description: find(/descr|detail|narrat|reference|name/),
    amount: find(/commission|amount|value|total|paid/),
  }
}

export interface UploadLine { policyNumber: string | null; description: string | null; amount: number }
export interface Skipped { row: number; reason: string }

/** Turns the rows into lines to add. A row that cannot be used is listed with its reason and left out. Row numbers are the row's place in the file. */
export function buildLines(rows: string[][], map: Mapping, hasHeader: boolean): { lines: UploadLine[]; skipped: Skipped[]; tooMany: boolean } {
  const lines: UploadLine[] = [], skipped: Skipped[] = []
  const start = hasHeader ? 1 : 0
  for (let i = start; i < rows.length; i++) {
    const r = rows[i], n = i + 1
    const cell = (c: number) => (c >= 0 && c < r.length ? r[c].trim() : "")
    const amount = parseAmount(cell(map.amount))
    if (amount === null) { skipped.push({ row: n, reason: cell(map.amount) === "" ? "No amount" : "The amount is not a number" }); continue }
    if (amount === 0) { skipped.push({ row: n, reason: "The amount is zero" }); continue }
    const policy = cell(map.policy), description = cell(map.description)
    if (policy.length > 60) { skipped.push({ row: n, reason: "The policy number is too long" }); continue }
    if (description.length > 200) { skipped.push({ row: n, reason: "The description is too long" }); continue }
    lines.push({ policyNumber: policy || null, description: description || null, amount })
  }
  return { lines: lines.slice(0, MAX_UPLOAD_LINES), skipped, tooMany: lines.length > MAX_UPLOAD_LINES }
}

/** The problem with the choices so far, or null when the upload can go ahead. */
export function uploadProblem(map: Mapping, built: { lines: UploadLine[]; tooMany: boolean }): string | null {
  if (map.amount === NO_COLUMN) return "Choose the amount column"
  if (built.tooMany) return `A file can add at most ${MAX_UPLOAD_LINES} lines at a time. Split the file and upload it in parts`
  if (built.lines.length === 0) return "No usable lines found with these columns"
  return null
}
