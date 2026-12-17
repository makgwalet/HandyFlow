/**
 * Card and EFT payments are taken on the card machine or by bank transfer, outside this app; the till records only a reference.
 * Full card numbers, CVVs and PINs must never be captured or stored (decision OD-06/14), so a reference that looks like a card number is refused.
 */
export function referenceProblem(ref: string, required: boolean): string | null {
  const t = ref.trim()
  if (!t) return required ? 'Enter the approval or reference from the machine or bank' : null
  const digits = t.replace(/[\s-]/g, '')
  if (/^\d{13,19}$/.test(digits)) return 'That looks like a card number. Enter only the approval or reference, never the card number'
  if (t.length > 60) return 'That reference is too long'
  return null
}

/** Methods this till can take. Account sales, gift cards and loyalty are in the web till, not here yet. */
export const METHODS = ['CASH', 'CARD', 'EFT'] as const
export type Method = (typeof METHODS)[number]
export const methodLabel = (m: string): string => (m === 'CASH' ? 'Cash' : m === 'CARD' ? 'Card' : m === 'EFT' ? 'EFT' : m)
