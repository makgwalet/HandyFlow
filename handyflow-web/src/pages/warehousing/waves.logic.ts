// Pick waves (server patch 0981). Pure helpers; the server checks everything again.

export const MAX_WAVE_ORDERS = 50

export type WaveStatus = "DRAFT" | "RELEASED" | "CANCELLED"

export const WAVE_STATUS: Record<WaveStatus, { label: string; bg: string; fg: string }> = {
  DRAFT: { label: "Draft", bg: "var(--hf-surface-muted)", fg: "var(--hf-text-muted)" },
  RELEASED: { label: "Released", bg: "var(--hf-info-soft)", fg: "var(--hf-info-text)" },
  CANCELLED: { label: "Cancelled", bg: "var(--hf-surface-muted)", fg: "var(--hf-text-muted)" },
}

export function waveProblem(clientId: string, orderCount: number): string | null {
  if (!clientId) return "Choose a client."
  if (orderCount < 1) return "Choose at least one order."
  if (orderCount > MAX_WAVE_ORDERS) return `A wave can hold at most ${MAX_WAVE_ORDERS} orders.`
  return null
}

/** "5 of 12 picks done, 1 short" for a released wave. */
export function progressText(open: number, done: number, short: number): string {
  const total = open + done + short
  if (total === 0) return "No picks yet"
  return `${done} of ${total} picks done${short > 0 ? `, ${short} short` : ""}`
}

/** Adding to a draft: at least one chosen, and the wave stays within its limit. */
export function addProblem(existing: number, chosen: number): string | null {
  if (chosen < 1) return "Choose at least one order."
  if (existing + chosen > MAX_WAVE_ORDERS) return `A wave can hold at most ${MAX_WAVE_ORDERS} orders.`
  return null
}
