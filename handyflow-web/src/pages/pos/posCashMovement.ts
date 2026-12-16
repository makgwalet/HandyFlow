// Helpers for cash drops, paid-outs and paid-ins (phase 2B). The server checks everything again; this only saves a round trip.

export type MovementType = "DROP" | "PAID_OUT" | "PAID_IN"

export const MOVEMENT_LABEL: Record<MovementType, string> = {
  DROP: "Drop to safe",
  PAID_OUT: "Paid out",
  PAID_IN: "Paid in",
}

/** Why the entry cannot be saved yet, or null when it can. */
export function movementProblem(type: MovementType, amount: string, reason: string): string | null {
  const n = Number(amount)
  if (!amount.trim() || !Number.isFinite(n) || n <= 0) return "Enter an amount above zero."
  if (!/^\d+(\.\d{1,2})?$/.test(amount.trim())) return "Use at most two decimals."
  if (type === "PAID_OUT" && !reason.trim()) return "Say what the money was paid out for."
  if (reason.trim().length > 200) return "Keep the reason to 200 characters."
  return null
}

/** A key kept until the entry is saved, so pressing Save twice, or retrying after a lost connection, records once. */
export function newClientKey(): string {
  try {
    if (typeof crypto !== "undefined" && "randomUUID" in crypto) return crypto.randomUUID()
  } catch { /* fall through */ }
  return `k${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`
}
