// Obligation types as people read them, and what picking one fills in. Pure.
export const OBLIGATION_TYPES = ['PAYMENT', 'DELIVERY', 'REPORTING', 'COMPLIANCE', 'NOTICE', 'PRICE_REVIEW', 'OTHER'] as const

const LABELS: Record<string, string> = { PRICE_REVIEW: 'Price review' }

export function typeLabel(t: string): string {
  return LABELS[t] ?? (t.charAt(0) + t.slice(1).toLowerCase().replace(/_/g, ' '))
}

interface Fill { title: string; recurrence: string }

/**
 * Choosing "Price review" is for a yearly price escalation (for example by CPI): it suggests the title and repeating every year, but never
 * overwrites what the person already typed or chose.
 */
export function fillForType(type: string, current: Fill): Partial<Fill> {
  if (type !== 'PRICE_REVIEW') return {}
  const out: Partial<Fill> = {}
  if (!current.title.trim()) out.title = 'Annual price review'
  if (current.recurrence === 'NONE') out.recurrence = 'ANNUALLY'
  return out
}
