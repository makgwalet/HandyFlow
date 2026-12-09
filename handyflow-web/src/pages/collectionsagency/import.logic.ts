// Pure helpers for importing a debtor portfolio from a spreadsheet saved as CSV.

export interface ImportLine {
  accountReference: string; debtorName: string; originalDebtAmount: number | null; debtorEmail: string
  debtorPhone: string; debtorAddress: string; originalDebtDate: string | null; originalCreditorName: string; debtorIdNumber: string
}
export interface ParseResult { lines: ImportLine[]; unknownColumns: string[]; missingRequired: string[]; rowNotes: { row: number; message: string }[] }

const ALIASES: Record<keyof ImportLine, string[]> = {
  accountReference: ["reference", "account reference", "account number", "account no", "account", "ref", "acc no", "accountreference"],
  debtorName: ["name", "debtor", "debtor name", "full name", "customer", "customer name", "debtorname"],
  originalDebtAmount: ["amount", "balance", "original amount", "debt amount", "outstanding", "amount owed", "originaldebtamount"],
  debtorEmail: ["email", "e-mail", "email address", "debtoremail"],
  debtorPhone: ["phone", "cell", "mobile", "telephone", "tel", "cellphone", "contact number", "debtorphone"],
  debtorAddress: ["address", "physical address", "postal address", "debtoraddress"],
  originalDebtDate: ["date", "debt date", "original debt date", "invoice date", "date of debt", "originaldebtdate"],
  originalCreditorName: ["creditor", "original creditor", "original creditor name", "originalcreditorname"],
  debtorIdNumber: ["id", "id number", "id no", "identity number", "debtoridnumber"],
}
const REQUIRED: (keyof ImportLine)[] = ["debtorName", "originalDebtAmount"]
const LABEL: Record<string, string> = { debtorName: "debtor name", originalDebtAmount: "amount" }

/** Split CSV text into rows of cells. Handles quoted cells, doubled quotes and commas, semicolons or tabs. */
export function splitCsv(text: string): string[][] {
  const firstLine = text.split(/\r?\n/).find(l => l.trim() !== "") ?? ""
  const delim = [",", ";", "\t"].map(d => ({ d, n: firstLine.split(d).length })).sort((a, b) => b.n - a.n)[0].d
  const rows: string[][] = []
  let row: string[] = [], cell = "", quoted = false
  for (let i = 0; i < text.length; i++) {
    const c = text[i]
    if (quoted) {
      if (c === '"' && text[i + 1] === '"') { cell += '"'; i++ }
      else if (c === '"') quoted = false
      else cell += c
    } else if (c === '"') quoted = true
    else if (c === delim) { row.push(cell); cell = "" }
    else if (c === "\n" || c === "\r") {
      if (c === "\r" && text[i + 1] === "\n") i++
      row.push(cell); cell = ""
      if (row.some(x => x.trim() !== "")) rows.push(row)
      row = []
    } else cell += c
  }
  row.push(cell)
  if (row.some(x => x.trim() !== "")) rows.push(row)
  return rows
}

/** Reads an amount written as 1234.50, 1 234,50, R1,234.50 or 1.234,50. Null when it is not a number. */
export function parseAmount(raw: string): number | null {
  let s = raw.replace(/\s|R|ZAR/gi, "")
  if (s === "") return null
  const lastComma = s.lastIndexOf(","), lastDot = s.lastIndexOf(".")
  if (lastComma >= 0 && lastDot >= 0) s = lastComma > lastDot ? s.replace(/\./g, "").replace(",", ".") : s.replace(/,/g, "")
  else if (lastComma >= 0) s = /,\d{1,2}$/.test(s) ? s.replace(",", ".") : s.replace(/,/g, "")
  if (!/^-?\d+(\.\d+)?$/.test(s)) return null
  return Math.round(Number(s) * 100) / 100
}

/** YYYY-MM-DD or DD/MM/YYYY (or with dashes or dots) to an ISO date; null when it is not a real date. */
export function parseDate(raw: string): string | null {
  const s = raw.trim()
  if (s === "") return null
  let y: number, m: number, d: number
  let mt = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(s)
  if (mt) { y = +mt[1]; m = +mt[2]; d = +mt[3] }
  else if ((mt = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/.exec(s))) { d = +mt[1]; m = +mt[2]; y = +mt[3] }
  else return null
  const dt = new Date(Date.UTC(y, m - 1, d))
  if (dt.getUTCFullYear() !== y || dt.getUTCMonth() !== m - 1 || dt.getUTCDate() !== d) return null
  return `${y}-${String(m).padStart(2, "0")}-${String(d).padStart(2, "0")}`
}

export function parseImport(text: string): ParseResult {
  const rows = splitCsv(text)
  if (rows.length === 0) return { lines: [], unknownColumns: [], missingRequired: [...REQUIRED].map(k => LABEL[k]), rowNotes: [] }
  const header = rows[0].map(h => h.trim().toLowerCase())
  const colOf: Partial<Record<keyof ImportLine, number>> = {}
  const unknown: string[] = []
  header.forEach((h, i) => {
    const key = (Object.keys(ALIASES) as (keyof ImportLine)[]).find(k => ALIASES[k].includes(h))
    if (key && colOf[key] === undefined) colOf[key] = i
    else if (h !== "") unknown.push(rows[0][i].trim())
  })
  const missing = REQUIRED.filter(k => colOf[k] === undefined).map(k => LABEL[k])
  const notes: { row: number; message: string }[] = []
  const get = (r: string[], k: keyof ImportLine) => (colOf[k] === undefined ? "" : (r[colOf[k]!] ?? "").trim())
  const lines: ImportLine[] = rows.slice(1).map((r, idx) => {
    const amountRaw = get(r, "originalDebtAmount")
    const amount = parseAmount(amountRaw)
    if (amountRaw !== "" && amount === null) notes.push({ row: idx + 1, message: `"${amountRaw}" is not an amount.` })
    const dateRaw = get(r, "originalDebtDate")
    const date = parseDate(dateRaw)
    if (dateRaw !== "" && date === null) notes.push({ row: idx + 1, message: `"${dateRaw}" is not a date. Use DD/MM/YYYY or YYYY-MM-DD.` })
    return {
      accountReference: get(r, "accountReference"), debtorName: get(r, "debtorName"), originalDebtAmount: amount,
      debtorEmail: get(r, "debtorEmail"), debtorPhone: get(r, "debtorPhone"), debtorAddress: get(r, "debtorAddress"),
      originalDebtDate: date, originalCreditorName: get(r, "originalCreditorName"), debtorIdNumber: get(r, "debtorIdNumber"),
    }
  })
  return { lines, unknownColumns: unknown, missingRequired: missing, rowNotes: notes }
}

/** Why a stated count or total typed by staff cannot be used, or null. Blank means "not stated". */
export function statedProblem(count: string, total: string): string | null {
  if (count.trim() !== "" && !(Number.isInteger(Number(count)) && Number(count) >= 0)) return "The number of accounts must be a whole number."
  if (total.trim() !== "" && parseAmount(total) === null) return "The total must be an amount."
  return null
}

export const toStated = (count: string, total: string) => ({
  statedCount: count.trim() === "" ? null : Number(count), statedTotal: total.trim() === "" ? null : parseAmount(total),
})
