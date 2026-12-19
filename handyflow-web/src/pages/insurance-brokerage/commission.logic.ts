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

/** What to tell staff after a policy is activated or renewed. With no premium there is nothing to take commission on, so no invoice is raised. */
export function activationMessage(verb: "activated" | "renewed", premium: number | null | undefined): string {
  const word = verb === "activated" ? "Policy activated" : "Policy renewed"
  return premium != null && premium > 0 ? `${word} — commission invoice raised` : `${word} — no commission invoice was raised because the premium is zero`
}

/** The picker label for a bank account, flagging one that is not linked to the ledger yet. */
export function bankAccountLabel(a: { name: string; linked: boolean }): string {
  return a.linked ? a.name : `${a.name} (not linked to the ledger)`
}
