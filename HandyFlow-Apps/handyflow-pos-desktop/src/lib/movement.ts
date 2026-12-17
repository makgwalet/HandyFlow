export type MovementType = 'DROP' | 'PAID_OUT' | 'PAID_IN'
export const MOVEMENT_LABEL: Record<MovementType, string> = { DROP: 'Drop to safe', PAID_OUT: 'Paid out', PAID_IN: 'Paid in' }

/** Why the entry cannot be saved yet, or null. The server checks again. */
export function movementProblem(type: MovementType, amount: string, reason: string): string | null {
  const t = amount.trim()
  if (!/^\d+(\.\d{1,2})?$/.test(t) || Number(t) <= 0) return 'Enter an amount above zero, with at most two decimals'
  if (type === 'PAID_OUT' && !reason.trim()) return 'Say what the money was paid out for'
  if (reason.trim().length > 200) return 'Keep the reason to 200 characters'
  return null
}
