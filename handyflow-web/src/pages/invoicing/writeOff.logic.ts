// src/pages/invoicing/writeOff.logic.ts
//
// Bad-debt write-offs: what the screens decide without asking the server. The server enforces every one of these again.
import { fmtR } from "./billing.logic"

export interface WriteOff {
  id: string; invoiceId: string; invoiceNumber: string | null; seq: number; amount: number; vatAmount: number; reliefClaimed: boolean
  reliefNote: string | null; debtSold: boolean; reason: string; status: "REQUESTED" | "APPROVED" | "REJECTED" | "REVERSED"
  requestedBy: string | null; requestedAt: string | null; decidedBy: string | null; decidedAt: string | null; decisionNote: string | null
  writtenOffOn: string | null; recovered: number; recoveredVat: number
}
export interface WriteOffSettings { vatPaymentsBasis: boolean; reliefYears: number }

export const WRITE_OFF_LABEL: Record<string, string> = { REQUESTED: "Waiting for approval", APPROVED: "Written off", REJECTED: "Rejected", REVERSED: "Reversed" }
export const MIN_REASON = 3
const cents = (n: number) => Math.round(n * 100)
const OPEN = ["ISSUED", "PARTIALLY_PAID", "OVERDUE"]

/** An invoice can be written off while it is open, has a balance and no request is already waiting. Returns the reason it cannot, or null. */
export function cannotWriteOff(status: string, balance: number, requestPending: boolean): string | null {
  if (requestPending) return "A write-off for this invoice is already waiting for approval."
  if (!OPEN.includes(status)) return "Only an open invoice can be written off."
  if (cents(balance) <= 0) return "Nothing is owing on this invoice."
  return null
}

export function requestError(amount: string, balance: number, reason: string): string | null {
  const a = Number(amount)
  if (!amount.trim() || !Number.isFinite(a) || a <= 0) return "Enter the amount to write off."
  if (cents(a) > cents(balance)) return `That is more than the ${fmtR(balance)} still owing.`
  if (reason.trim().length < MIN_REASON) return "Say why this debt cannot be collected."
  return null
}

export function recoveryError(amount: string, bankAccountId: string, writtenOff: number, recovered: number): string | null {
  const a = Number(amount)
  if (!amount.trim() || !Number.isFinite(a) || a <= 0) return "Enter the amount received."
  if (!bankAccountId) return "Choose the bank account the money was paid into."
  const left = writtenOff - recovered
  if (cents(a) > cents(left)) return `Only ${fmtR(left)} of what was written off is still unrecovered.`
  return null
}

export const totalWrittenOff = (rows: Pick<WriteOff, "status" | "amount">[]) => rows.filter(w => w.status === "APPROVED").reduce((s, w) => s + Number(w.amount), 0)
export const totalRecovered = (rows: Pick<WriteOff, "status" | "recovered">[]) => rows.filter(w => w.status === "APPROVED").reduce((s, w) => s + Number(w.recovered), 0)

/** The person who asked cannot approve their own request (the server refuses too). */
export const canDecide = (w: Pick<WriteOff, "status" | "requestedBy">, me: string | undefined) => w.status === "REQUESTED" && (!me || w.requestedBy !== me)

/** One line saying what the write-off does to VAT. */
export function vatText(w: Pick<WriteOff, "status" | "reliefClaimed" | "vatAmount" | "reliefNote">): string {
  if (w.status === "REQUESTED") return "The VAT relief is worked out when it is approved."
  if (w.reliefClaimed) return `${fmtR(w.vatAmount)} of VAT can be claimed back.`
  return w.reliefNote ? `No VAT claim: ${w.reliefNote}` : "No VAT can be claimed."
}
