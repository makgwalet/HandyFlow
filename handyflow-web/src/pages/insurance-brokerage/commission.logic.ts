// Colours for a commission invoice's status. The server says PARTIAL (not PARTIALLY_PAID); both are kept so older values still show.
export type Tone = "neutral" | "info" | "success" | "warning" | "danger"
export const COMMISSION_TONE: Record<string, Tone> = {
  PAID: "success", CREDITED: "neutral", PARTIAL: "warning", PARTIALLY_PAID: "warning", OVERDUE: "danger", SENT: "info", DRAFT: "neutral", ISSUED: "info",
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

/** What is wrong with a credit note as typed, or null when it is fine. The amount includes VAT. The server checks the same things. */
export function creditProblem(balance: number, amount: string, reason: string): string | null {
  const t = amount.trim(), n = Number(t)
  if (t === "" || !Number.isFinite(n) || n <= 0) return "Enter an amount above 0"
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return "Enter the credit in rands and cents"
  if (n > balance + 0.005) return "That is more than the balance still owing"
  const r = reason.trim()
  if (r.length < 5) return "Give a reason, so it can be explained later"
  if (r.length > 300) return "The reason is too long"
  if (/\d(?:[ -]?\d){12}/.test(r)) return "Do not put identity numbers in a note"
  return null
}

/** What to fill in on the credit note dialog for an invoice whose policy was cancelled or lapsed: everything still owing, and a reason. Staff confirm or change it; nothing is sent from here. */
export function creditPrefill(policyStatus: string | undefined, balance: number): { amount: string; reason: string } {
  const reason = policyStatus === "CANCELLED" ? "Policy cancelled" : policyStatus === "LAPSED" ? "Policy lapsed" : ""
  return { amount: reason && balance > 0 ? balance.toFixed(2) : "", reason }
}

export const CREDIT_ON_CANCEL_NOTE = "When a policy is cancelled, also raise a credit note for what is still owing on each of its sent commission invoices (the same credit note as one raised by hand, with its ledger entry). Money already paid is not touched. Off unless you turn it on, and it does not undo itself if the policy is reinstated."
export const cancelCreditNote = (on: boolean) => (on ? "Cancelling a policy will credit what is still owing on its sent commission invoices." : "")

const CANCEL_BASE = "A cancelled policy cannot be edited or renewed."
/** The words on the cancel dialog: what happens to the policy's commission invoices. */
export const cancelIntro = (creditOn: boolean) => creditOn
  ? `${CANCEL_BASE} Your company has switched on crediting at cancellation: a credit note is raised for what is still owing on each sent commission invoice of this policy. Money already paid is not touched.`
  : `${CANCEL_BASE} Its commission invoice is not changed: review it afterwards on the Commission screen.`
