// Checks and wording for insurer commission statements. The server checks the same things.
export function statementProblem(s: { insurerId: string; reference: string; date: string }): string | null {
  if (!s.insurerId) return "Choose the insurer"
  if (!s.reference.trim()) return "Enter the statement reference"
  if (s.reference.trim().length > 60) return "The reference is too long"
  if (!s.date) return "Enter the statement date"
  return null
}

export function lineProblem(l: { policyNumber: string; amount: string }): string | null {
  const t = l.amount.trim()
  if (t === "" || !Number.isFinite(Number(t)) || Number(t) === 0) return "Enter an amount, not zero. A charge back is a negative amount"
  if (l.policyNumber.trim().length > 60) return "The policy number is too long"
  return null
}

/** Received minus expected, in words: what a person reads in the table. */
export function differenceLabel(expected: number, received: number): string {
  const d = Math.round((received - expected) * 100) / 100
  if (d === 0) return "Matches"
  return d > 0 ? `Paid R${d.toFixed(2)} more` : `Short by R${(-d).toFixed(2)}`
}

/** What is wrong with a clawback as typed, or null when it is fine. remaining is what is left to take back from the expected commission. */
export function clawbackProblem(c: { amount: string; reason: string }, remaining: number): string | null {
  const t = c.amount.trim(), n = Number(t)
  if (t === "" || !Number.isFinite(n) || n <= 0) return "Enter the amount taken back, more than zero"
  if (n > remaining + 0.004) return "The total taken back cannot be more than the commission expected"
  if (!c.reason.trim()) return "Enter the reason"
  if (c.reason.trim().length > 200) return "The reason is too long"
  return null
}

/** A note for the expected-commission table when the policy is no longer running normally. */
export function riskLabel(policyStatus: string | null | undefined): string | null {
  if (policyStatus === "CANCELLED") return "Policy cancelled"
  if (policyStatus === "LAPSED") return "Policy lapsed: at risk"
  return null
}

export interface ClawbackProposal { amount: number | null; daysLeft: number; termDays: number; note: string }
export const clawbackProposalUrl = (expectedId: string) => `/api/v1/insurance-brokerage/expected-commissions/${encodeURIComponent(expectedId)}/clawback-proposal`

/** What to put in the clawback form from a suggestion: the amount and a reason that says how it was worked out. Nothing is recorded by this. A bad answer fills nothing. */
export function proposalFill(p: unknown): { amount: string; reason: string } | null {
  const q = p as Partial<ClawbackProposal> | null
  if (!q || typeof q.amount !== "number" || !Number.isFinite(q.amount) || q.amount <= 0) return null
  const days = typeof q.daysLeft === "number" && typeof q.termDays === "number" ? `${q.daysLeft} of ${q.termDays} days of the term left` : "days left in the term"
  return { amount: q.amount.toFixed(2), reason: `Pro rata: ${days}`.slice(0, 200) }
}

/** Whether commission can be recorded as taken back: while still expected, and on a void row only when the policy was cancelled. The server decides the same way. */
export const canTakeBack = (status: string, policyStatus: string): boolean => status === "EXPECTED" || (status === "VOID" && policyStatus === "CANCELLED")
