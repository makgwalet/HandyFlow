// Wording and checks for the claims assistance log. The server decides; this saves a round trip.
// The brokerage does not decide claims. Amounts are notes only: nothing is paid, posted or counted towards commission.

export const STATUSES = [["REPORTED", "Reported"], ["SENT", "Sent to insurer"], ["ASSESSMENT", "In assessment"], ["SETTLED", "Settled"], ["REJECTED", "Rejected"], ["CLOSED", "Closed"]] as const
export const STATUS_TONE: Record<string, "neutral" | "info" | "warning" | "success" | "danger"> = { REPORTED: "neutral", SENT: "info", ASSESSMENT: "warning", SETTLED: "success", REJECTED: "danger", CLOSED: "neutral" }
const MAX = 10_000_000_000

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

export interface ClaimForm { policyId: string; incidentDate: string; description: string; amountClaimed: string }

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function claimProblem(f: ClaimForm, today: string, needPolicy: boolean): string | null {
  if (needPolicy && !f.policyId) return "Choose the policy"
  if (!f.incidentDate) return "Enter the date it happened"
  if (f.incidentDate > today) return "The date it happened cannot be in the future"
  const d = f.description.trim()
  if (d.length < 3) return "Describe what happened in a few words"
  if (d.length > 1000) return "The description is too long"
  if (looksLikeIdNumber(d)) return "Do not put identity numbers in a description"
  if (f.amountClaimed.trim()) {
    const n = Number(f.amountClaimed)
    if (!Number.isFinite(n) || n < 0 || n > MAX) return "Enter an amount of zero or more"
  }
  return null
}

export function claimRequest(f: ClaimForm) {
  return { policyId: f.policyId, incidentDate: f.incidentDate, description: f.description.trim(), amountClaimed: f.amountClaimed.trim() ? Number(f.amountClaimed) : null }
}

export type Needs = "amount" | "note" | null

/** What staff can do next with a claim. Closing early (withdrawn) needs a note; closing after settled or rejected does not. */
export function nextMoves(status: string): { to: string; label: string; needs: Needs }[] {
  switch (status) {
    case "REPORTED": return [{ to: "SENT", label: "Sent to insurer", needs: null }, { to: "CLOSED", label: "Withdraw", needs: "note" }]
    case "SENT": return [{ to: "ASSESSMENT", label: "In assessment", needs: null }, { to: "SETTLED", label: "Settled", needs: "amount" }, { to: "REJECTED", label: "Rejected", needs: "note" }, { to: "CLOSED", label: "Withdraw", needs: "note" }]
    case "ASSESSMENT": return [{ to: "SETTLED", label: "Settled", needs: "amount" }, { to: "REJECTED", label: "Rejected", needs: "note" }, { to: "CLOSED", label: "Withdraw", needs: "note" }]
    case "SETTLED": case "REJECTED": return [{ to: "CLOSED", label: "Close", needs: null }]
    default: return []
  }
}

export interface MoveForm { reference: string; amount: string; note: string }

/** The problem with what was typed for a move, or null. */
export function moveProblem(needs: Needs, f: MoveForm): string | null {
  if (f.reference.trim().length > 60) return "The insurer's reference is too long"
  if (needs === "amount") {
    const n = Number(f.amount)
    if (!f.amount.trim() || !Number.isFinite(n) || n < 0 || n > MAX) return "Enter the amount settled"
  }
  const t = f.note.trim()
  if (t.length > 500) return "The note is too long"
  if (looksLikeIdNumber(t)) return "Do not put identity numbers in a note"
  if (needs === "note" && t.length < 3) return "Say why in a few words"
  return null
}

export function moveRequest(to: string, needs: Needs, f: MoveForm) {
  return { status: to, insurerReference: f.reference.trim() || null, amountSettled: needs === "amount" ? Number(f.amount) : null, note: f.note.trim() || null }
}

export function claimLine(rows: { status: string }[]): string {
  const open = rows.filter(r => r.status !== "CLOSED").length
  if (rows.length === 0) return "No claims to show."
  return open === 0 ? "Every claim here is closed." : `${open} claim${open === 1 ? " is" : "s are"} still open.`
}
