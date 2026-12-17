// Gift cards at the till (G9). The server decides everything; these only catch the plain mistakes before a request is sent, in the server's own words.
import { looksLikeCardNumber, CARD_NUMBER_WARNING } from "./posCardGuard"

export interface CardView {
  id: string; kind: string; maskedCode: string; status: string; faceValue: number | string; balance: number | string
  expiresAt: string | null; customerId: string | null; issuedAt: string | null; activatedAt: string | null; spendable: boolean; problem: string | null
}
export interface Sold { card: CardView; code: string | null; change: number | string; repeat: boolean; slipNumber: string | null }
export interface SlipView { slipNumber: string; printCount: number; html: string }
export interface LiabilityRow { kind: string; status: string; cards: number; balance: number | string }
export interface Liability {
  asAt: string; rows: LiabilityRow[]; outstanding: number | string; issued: number | string; redeemed: number | string; returned: number | string
  adjusted: number | string; expired: number | string; cancelled: number | string; expiringIn30Days: number | string; dueToExpire: number | string
  reconciliationDifference: number | string; cardsOutOfBalance: number
}

export const SALE_METHODS = ["CASH", "CARD", "EFT"] as const
export type SaleMethod = (typeof SALE_METHODS)[number]

export function methodLabel(m: string): string {
  return m === "CASH" ? "Cash" : m === "CARD" ? "Card machine" : m === "EFT" ? "EFT" : m
}

/**
 * A money amount typed by a person: more than zero, at most two decimals, a dot for the decimals. Spaces are ignored ("1 250.00"). A comma is refused,
 * not guessed at: it is a thousands mark to some people and the decimal mark to others, and a wrong guess puts a hundred times too much on a card.
 */
export function parseAmount(text: string | null | undefined): number | null {
  const t = (text ?? "").replace(/\s/g, "")
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return null
  const n = Number(t)
  return n > 0 && Number.isFinite(n) ? n : null
}

/** The first thing wrong with a card sale, or null. Same checks as the server, same words. */
export function sellProblem(method: string, amountText: string, tenderedText: string, reference: string): string | null {
  if (!(SALE_METHODS as readonly string[]).includes(method)) return "A card can be paid for in cash, by card or by EFT"
  const amount = parseAmount(amountText)
  if (amount === null) return "Enter the card's value: more than zero, with a dot and at most two decimals, for example 150.50"
  if (method === "CASH") {
    const tendered = parseAmount(tenderedText)
    if (tendered === null || tendered < amount) return "The cash handed over is less than the card's value"
    return null
  }
  if (!reference.trim()) return "Enter the approval or reference from the card machine or bank"
  if (looksLikeCardNumber(reference)) return CARD_NUMBER_WARNING
  return null
}

/** Change to give back, in cents-safe arithmetic. Zero for anything but cash. */
export function changeFor(method: string, amountText: string, tenderedText: string): number {
  if (method !== "CASH") return 0
  const a = parseAmount(amountText), t = parseAmount(tenderedText)
  if (a === null || t === null) return 0
  return Math.max(0, Math.round((t - a) * 100) / 100)
}

export function statusText(card: Pick<CardView, "status" | "spendable" | "problem">): string {
  if (card.spendable) return "Ready to spend"
  if (card.problem) return card.problem
  switch (card.status) {
    case "PENDING": return "Not activated yet"
    case "CANCELLED": return "Cancelled"
    case "EXPIRED": return "Expired"
    default: return card.status
  }
}

/** What the "owed" figures must satisfy to be trusted: the entries add up to the balances and no card disagrees with its own entries. */
export function liabilityTrouble(l: Pick<Liability, "reconciliationDifference" | "cardsOutOfBalance">): string | null {
  if (Number(l.reconciliationDifference) !== 0) return `The card entries and balances differ by ${l.reconciliationDifference}. Do not rely on these figures; tell your accountant.`
  if (l.cardsOutOfBalance > 0) return `${l.cardsOutOfBalance} card(s) hold a balance that does not match their own entries. Do not rely on these figures; tell your accountant.`
  return null
}
