// Wording and checks for the client fees record. The server decides; this saves a round trip.
// A fee is a record only: nothing is invoiced or posted, and no price is supplied. Staff type the amount.

export const STATUSES = [["CHARGED", "Charged"], ["PAID", "Paid"], ["WAIVED", "Waived"]] as const
export const STATUS_TONE: Record<string, "warning" | "success" | "neutral"> = { CHARGED: "warning", PAID: "success", WAIVED: "neutral" }
export const AMOUNT_MAX = 1000000000

export function statusLabel(code: string): string {
  return STATUSES.find(([c]) => c === code)?.[1] ?? code
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface FeeForm { clientId: string; policyId: string; feeTypeId: string; amount: string; chargedOn: string; reference: string; note: string }

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function feeProblem(f: FeeForm, today: string, isNew: boolean): string | null {
  if (isNew && !f.clientId) return "Choose the client"
  if (isNew && !f.feeTypeId) return "Choose a fee type"
  const n = Number(f.amount)
  if (f.amount.trim() === "" || !Number.isFinite(n) || n <= 0) return "Enter the fee amount"
  if (n > AMOUNT_MAX) return "The fee amount is too large"
  if (!f.chargedOn) return "Enter the date the fee was charged"
  if (f.chargedOn > today) return "The date charged cannot be in the future"
  if (f.reference.trim().length > 60) return "The reference is too long"
  if (f.note.trim().length > 500) return "The note is too long"
  if (looksLikeIdNumber(f.note) || looksLikeIdNumber(f.reference)) return "Do not put identity numbers on a fee"
  return null
}

export function feeRequest(f: FeeForm) {
  return { clientId: f.clientId, policyId: f.policyId || null, feeTypeId: f.feeTypeId, amount: Number(f.amount), chargedOn: f.chargedOn, reference: f.reference.trim() || null, note: f.note.trim() || null }
}

/** What staff can do next with a fee. Nothing once paid or waived. */
export function nextMoves(status: string): { to: string; label: string }[] {
  return status === "CHARGED" ? [{ to: "PAID", label: "Mark paid" }, { to: "WAIVED", label: "Waive" }] : []
}

export function moveProblem(to: string, paidOn: string, reason: string, chargedOn: string, today: string): string | null {
  if (to === "PAID") {
    if (!paidOn) return "Enter the date it was paid"
    if (paidOn > today) return "The date paid cannot be in the future"
    if (paidOn < chargedOn) return "The date paid cannot be before the date charged"
    return null
  }
  const r = reason.trim()
  if (r.length < 3) return "Say why in a few words"
  if (r.length > 500) return "The reason is too long"
  if (looksLikeIdNumber(r)) return "Do not put identity numbers in a reason"
  return null
}

export function moveRequest(to: string, paidOn: string, reason: string) {
  return { status: to, paidOn: to === "PAID" ? paidOn : null, reason: to === "WAIVED" ? reason.trim() : null }
}

/** One line over the list: how much is still owed to the brokerage. Counts and sums only what is shown. */
export function feesLine(rows: { status: string; amount: number }[]): string {
  if (rows.length === 0) return "No fees to show."
  const open = rows.filter(r => r.status === "CHARGED")
  if (open.length === 0) return "Every fee here is paid or waived."
  const total = open.reduce((a, r) => a + r.amount, 0)
  return `${open.length} fee${open.length === 1 ? "" : "s"} still charged, ${total.toFixed(2)} in total.`
}
