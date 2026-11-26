import type { Correction, CorrectionStatus } from "../../types/payCorrections.types"

export const STATUS_LABEL: Record<CorrectionStatus, string> = {
  RAISED: "Waiting for approval", APPROVED: "Approved", COMPLETED: "Done", REJECTED: "Rejected", CANCELLED: "Cancelled",
}

export type CorrectionFilter = "open" | "all"

export function filterCorrections(items: Correction[], filter: CorrectionFilter): Correction[] {
  return filter === "all" ? items : items.filter(c => c.status === "RAISED" || c.status === "APPROVED")
}

/** Equal instalments to the cent, the first ones carrying any remainder. Matches the server's plan. */
export function planInstalments(total: number, count: number): number[] {
  const cents = Math.round(total * 100)
  if (!(cents > 0) || count < 1) return []
  const base = Math.floor(cents / count)
  const extra = cents - base * count
  return Array.from({ length: count }, (_, i) => (base + (i < extra ? 1 : 0)) / 100)
}

/** Why the form cannot be sent yet, or null. */
export function raiseProblem(form: { employeeId: string; amount: string; instalments: number; reason: string }): string | null {
  if (!form.employeeId) return "Choose the employee."
  const amount = Number(form.amount)
  if (!form.amount.trim() || !(amount > 0)) return "Enter an amount above zero."
  if (!/^\d+(\.\d{1,2})?$/.test(form.amount.trim())) return "Use at most two decimals."
  if (form.instalments < 1 || form.instalments > 12) return "Spread it over 1 to 12 runs."
  if (form.reason.trim().length < 5) return "Say what went wrong and how the amount was worked out."
  return null
}
