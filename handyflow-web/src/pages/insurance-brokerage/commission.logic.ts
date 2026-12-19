// Colours for a commission invoice's status. The server says PARTIAL (not PARTIALLY_PAID); both are kept so older values still show.
export type Tone = "neutral" | "info" | "success" | "warning" | "danger"
export const COMMISSION_TONE: Record<string, Tone> = {
  PAID: "success", PARTIAL: "warning", PARTIALLY_PAID: "warning", OVERDUE: "danger", SENT: "info", DRAFT: "neutral", ISSUED: "info",
}

/** What is wrong with the VAT rate an admin typed, or null when it is fine. Empty is not allowed: type 0 for no VAT. */
export function vatRateProblem(text: string): string | null {
  const t = text.trim()
  if (t === "") return "Enter a rate, or 0 for no VAT"
  const n = Number(t)
  if (!Number.isFinite(n) || n < 0 || n > 100) return "The VAT rate must be between 0 and 100"
  return null
}

/** What is wrong with a new insurer agreement as typed, or null when it is fine. The server checks the same things. */
export function agreementProblem(a: { insurerId: string; ratePct: string; from: string; to: string }): string | null {
  if (!a.insurerId) return "Choose the insurer"
  const r = a.ratePct.trim()
  if (r === "" || !Number.isFinite(Number(r)) || Number(r) < 0 || Number(r) > 100) return "Commission must be between 0 and 100%"
  if (!a.from) return "Enter the date the agreement starts"
  if (a.to && a.to < a.from) return "The end date cannot be before the start date"
  return null
}
