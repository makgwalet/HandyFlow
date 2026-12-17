// Gift cards at the till (G9). The server decides everything; these only catch the plain mistakes before a request is sent, in the server's own words.
import { looksLikeCardNumber, CARD_NUMBER_WARNING } from "./posCardGuard"

export interface CardView {
  id: string; kind: string; maskedCode: string; status: string; faceValue: number | string; balance: number | string
  expiresAt: string | null; customerId: string | null; issuedAt: string | null; activatedAt: string | null; spendable: boolean; problem: string | null
}
export interface Sold { card: CardView; code: string | null; change: number | string; repeat: boolean; slipNumber: string | null }
export interface CreditWaiting { refundId: string; refundNumber: string; amount: number | string; customerName: string | null; at: string | null }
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

export interface CardSettings { enabled: boolean; lockFailures: number | null; lockMinutes: number | null; maxSingle: number | string | null; maxDaily: number | string | null; expiryMonths: number | null }
export interface AdjustmentView {
  id: string; cardId: string; maskedCode: string | null; change: number | string; reason: string; status: string
  requestedBy: string | null; requestedAt: string; decidedBy: string | null; decidedAt: string | null; decisionNote: string | null
}

/** A whole number from text, or null when blank. NaN-free: anything that is not a whole number is "bad". */
function wholeOrNull(text: string): number | null | "bad" {
  const t = text.trim()
  if (t === "") return null
  return /^\d+$/.test(t) ? Number(t) : "bad"
}

/** The settings screen's fields turned into what the server takes, or the first problem, in the server's words. Blank means "none set". */
export function settingsFromForm(f: { enabled: boolean; lockFailures: string; lockMinutes: string; maxSingle: string; maxDaily: string; expiryMonths: string }):
  { ok: true; value: CardSettings } | { ok: false; problem: string } {
  const lf = wholeOrNull(f.lockFailures), lm = wholeOrNull(f.lockMinutes), em = wholeOrNull(f.expiryMonths)
  if (lf === "bad" || (lf !== null && lf < 1)) return { ok: false, problem: "The number of wrong codes before a lock must be at least 1" }
  if (lm === "bad" || (lm !== null && lm < 1)) return { ok: false, problem: "The lock period must be at least 1 minute" }
  const single = f.maxSingle.trim() === "" ? null : parseAmount(f.maxSingle)
  const daily = f.maxDaily.trim() === "" ? null : parseAmount(f.maxDaily)
  if (f.maxSingle.trim() !== "" && single === null) return { ok: false, problem: "The most one card may hold must be more than zero, with a dot and at most two decimals" }
  if (f.maxDaily.trim() !== "" && daily === null) return { ok: false, problem: "The daily limit must be more than zero, with a dot and at most two decimals" }
  if (single !== null && daily !== null && single > daily) return { ok: false, problem: "The most one card may hold cannot be above the daily limit" }
  if (em === "bad" || (em !== null && (em < 1 || em > 120))) return { ok: false, problem: "The expiry period must be between 1 and 120 months" }
  if (f.enabled && (lf === null || lm === null)) return { ok: false, problem: "Set how many wrong codes lock lookups, and for how long, before turning gift cards on" }
  return { ok: true, value: { enabled: f.enabled, lockFailures: lf, lockMinutes: lm, maxSingle: single, maxDaily: daily, expiryMonths: em } }
}

/** A signed money change typed by a person ("-20.00" or "20"). Not zero, at most two decimals, a dot. Null when it is not one. */
export function parseChange(text: string | null | undefined): number | null {
  const t = (text ?? "").replace(/\s/g, "")
  const m = /^([+-]?)(\d+(?:\.\d{1,2})?)$/.exec(t)
  if (!m) return null
  const n = Number(m[2])
  return n > 0 ? (m[1] === "-" ? -n : n) : null
}

/** The first thing wrong with a balance-change request, or null. The server checks again, and checks again at approval. */
export function adjustmentProblem(changeText: string, reason: string): string | null {
  if (parseChange(changeText) === null) return "The change must not be zero, with a dot and at most two decimals. Use a minus sign to take money off."
  if (!reason.trim()) return "Say why the balance is being adjusted"
  if (reason.trim().length > 200) return "The reason can be at most 200 characters"
  return null
}

export function adjustmentStatusText(status: string): string {
  return status === "PENDING" ? "Waiting for someone else to approve" : status === "APPROVED" ? "Approved" : status === "REJECTED" ? "Refused" : status
}

/**
 * Paying a whole sale with one gift card at the till. Null when the card can be tried. {@code balance} is what a balance check showed, or null if none was done
 * (the server still checks). A card that holds less than the total is stopped here with the numbers, because part payment is not on this screen yet.
 */
export function cardTenderProblem(code: string, total: number, balance: number | null): string | null {
  if (!code.trim()) return "Enter the gift card code"
  if (balance !== null && balance + 0.000001 < total) {
    return `The card holds R ${balance.toFixed(2)}, less than the total R ${total.toFixed(2)}. Paying part by card is not on this screen yet.`
  }
  return null
}

/** Why a card cannot be cancelled from the screen (mirrors the server; the server still decides). */
export function cancelProblem(status: string, reason: string): string | null {
  if (status === "CANCELLED") return "This card is already cancelled"
  if (status === "EXPIRED") return "This card has already expired"
  if (!reason.trim()) return "Say why the card is being cancelled"
  return null
}

/** Why a card cannot be replaced: only an active card with something left, not past its expiry. */
export function replaceProblem(card: { status: string; balance: number | string; expiresAt: string | null }, reason: string, now: Date = new Date()): string | null {
  if (card.status !== "ACTIVE") return "Only an active card can be replaced"
  if (card.expiresAt && now.getTime() >= new Date(card.expiresAt).getTime()) return "This card has expired and cannot be replaced"
  if (!(Number(card.balance) > 0)) return "There is nothing left on this card to move"
  if (!reason.trim()) return "Say why the card is being replaced"
  return null
}
