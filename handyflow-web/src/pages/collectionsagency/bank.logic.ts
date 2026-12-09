// Pure helpers for the trust bank statement check: reading a statement saved as CSV and describing the result.
import { splitCsv, parseAmount, parseDate } from "./import.logic"

export interface StatementLine { date: string; description: string; reference: string; amount: number }
export interface StatementParse { lines: StatementLine[]; missing: string[]; rowNotes: { row: number; message: string }[] }

const ALIASES: Record<string, string[]> = {
  date: ["date", "transaction date", "posting date", "value date"],
  description: ["description", "narrative", "details", "transaction description"],
  reference: ["reference", "ref", "payment reference", "beneficiary reference", "your reference"],
  amount: ["amount", "transaction amount"],
  credit: ["credit", "credits", "money in", "deposit", "deposits"],
  debit: ["debit", "debits", "money out", "withdrawal", "withdrawals"],
}

/** Reads a bank statement. Needs a date column and either an amount column or credit and debit columns. Debits come in negative. */
export function parseStatement(text: string): StatementParse {
  const rows = splitCsv(text)
  if (rows.length === 0) return { lines: [], missing: ["date", "amount"], rowNotes: [] }
  const header = rows[0].map(h => h.trim().toLowerCase())
  const col: Record<string, number> = {}
  for (const [key, names] of Object.entries(ALIASES)) { const i = header.findIndex(h => names.includes(h)); if (i >= 0) col[key] = i }
  const missing: string[] = []
  if (col.date === undefined) missing.push("date")
  if (col.amount === undefined && col.credit === undefined) missing.push("amount (or credit and debit)")
  if (missing.length) return { lines: [], missing, rowNotes: [] }
  const lines: StatementLine[] = [], rowNotes: { row: number; message: string }[] = []
  rows.slice(1).forEach((r, idx) => {
    const n = idx + 2, cell = (k: string) => (col[k] === undefined ? "" : (r[col[k]] ?? "").trim())
    const date = parseDate(cell("date"))
    let amount: number | null
    if (col.amount !== undefined) amount = parseAmount(cell("amount"))
    else {
      const cr = parseAmount(cell("credit")) ?? 0, dr = parseAmount(cell("debit")) ?? 0
      amount = cell("credit") === "" && cell("debit") === "" ? null : Math.round((Math.abs(cr) - Math.abs(dr)) * 100) / 100
    }
    if (!date) { rowNotes.push({ row: n, message: "Row " + n + ": the date is missing or not a real date, so it was left out." }); return }
    if (amount === null) { rowNotes.push({ row: n, message: "Row " + n + ": the amount is missing or not a number, so it was left out." }); return }
    lines.push({ date, description: cell("description"), reference: cell("reference"), amount })
  })
  return { lines, missing: [], rowNotes }
}

export interface Receipt { id: string; clientName: string; accountReference: string | null; date: string; amount: number; reference: string | null }
export interface BankLine {
  id: string; date: string; description: string | null; reference: string | null; amount: number; status: "UNMATCHED" | "MATCHED" | "IGNORED"
  matchKind: string | null; ignoreReason: string | null; matched: Receipt | null; suggestionKind: "EXACT" | "SUGGESTED" | "NONE" | null; suggestion: Receipt | null; reason: string | null
}

export function statusLabel(l: BankLine): string {
  if (l.status === "MATCHED") return l.matchKind === "AUTO" ? "Matched automatically" : "Matched by hand"
  if (l.status === "IGNORED") return "Not a debtor payment"
  return l.amount > 0 ? "Not matched" : "Money out (not checked)"
}

/** Only credits can be matched to receipts; money out is shown but not checked here. */
export const canMatch = (l: BankLine) => l.status === "UNMATCHED" && l.amount > 0

export interface Summary { balances: { ledgerHeld: number; bankBalance: number; difference: number }; unmatchedCredits: number; receiptsWithoutBankLine: number; unmatchedCreditCount: number; receiptsWithoutBankLineCount: number }

/** One plain sentence about the gap between the ledger and the bank. */
export function differenceSentence(s: Summary): string {
  const d = Math.round(s.balances.difference * 100) / 100
  if (d === 0) return "The bank balance equals the amount held for clients."
  const f = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(Math.abs(n))
  return d > 0 ? "The bank holds " + f(d) + " more than the ledger says is held for clients." : "The bank holds " + f(d) + " less than the ledger says is held for clients."
}
