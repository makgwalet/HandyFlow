import type { Cell } from "./csvExport"

export interface LedgerLine {
  journalEntryId: string | null; entryNumber: string | null; entryDate: string; description: string
  lineDescription: string | null; debit: number | null; credit: number | null; balance: number
}
export interface GeneralLedger {
  accountCode: string; accountName: string; accountType: string; active: boolean
  from: string; to: string; broughtForward: number; lines: LedgerLine[]
  totalDebit: number; totalCredit: number; closing: number
}

/** A balance is debit minus credit: positive is a debit (Dr), negative a credit (Cr). */
export function drCr(n: number): string {
  const s = Math.abs(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  return `R ${s} ${n < 0 ? "Cr" : "Dr"}`
}

export function ledgerCsvRows(l: GeneralLedger): Cell[][] {
  const rows: Cell[][] = [
    ["General ledger", `${l.accountCode} ${l.accountName}`],
    ["Period", `${l.from} to ${l.to}`],
    [],
    ["Date", "Entry", "Description", "Debit", "Credit", "Balance (debit minus credit)"],
    [l.from, "", "Brought forward", null, null, l.broughtForward],
  ]
  for (const x of l.lines) rows.push([x.entryDate, x.entryNumber ?? "", x.lineDescription || x.description, x.debit, x.credit, x.balance])
  rows.push([l.to, "", "Closing balance", l.totalDebit, l.totalCredit, l.closing])
  return rows
}

export function ledgerFileBase(l: GeneralLedger): string {
  return `general-ledger-${l.accountCode}-${l.from}-to-${l.to}`
}

/** Postings in the ledger: the real journal lines, not the "Transferred to retained earnings" rows added at a year end. */
export function postingCount(l: GeneralLedger): number {
  return l.lines.filter(x => x.journalEntryId).length
}
