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
