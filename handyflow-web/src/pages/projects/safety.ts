// src/pages/projects/safety.ts
// Incident types and the two small rules the form uses. The server applies the same rules (SafetyRules.java).
export const INCIDENT_TYPES = [
  { key: 'NEAR_MISS', label: 'Near miss' }, { key: 'FIRST_AID', label: 'First aid' }, { key: 'MEDICAL', label: 'Medical treatment' },
  { key: 'LOST_TIME', label: 'Lost-time injury' }, { key: 'DAMAGE', label: 'Property damage' }, { key: 'ENVIRONMENTAL', label: 'Environmental' },
  { key: 'FATALITY', label: 'Fatality' },
] as const

export const typeLabel = (key: string) => INCIDENT_TYPES.find(t => t.key === key)?.label ?? key

export const involvesPerson = (type: string) => ['FIRST_AID', 'MEDICAL', 'LOST_TIME', 'FATALITY'].includes(type)

/** Serious injuries are suggested as reportable; the person recording it decides. */
export const reportableSuggested = (type: string, daysLost: number) =>
  type === 'FATALITY' || type === 'LOST_TIME' || (type === 'MEDICAL' && daysLost > 0)

export const PERMIT_TYPES = [
  { key: 'HOT_WORK', label: 'Hot work' }, { key: 'HEIGHTS', label: 'Work at heights' }, { key: 'CONFINED_SPACE', label: 'Confined space' },
  { key: 'EXCAVATION', label: 'Excavation' }, { key: 'ELECTRICAL', label: 'Electrical isolation' }, { key: 'LIFTING', label: 'Lifting operation' },
  { key: 'OTHER', label: 'Other' },
] as const

export const permitTypeLabel = (key: string) => PERMIT_TYPES.find(t => t.key === key)?.label ?? key

/** Tone for a permit state or induction state pill. */
export const stateTone = (state: string): 'success' | 'warning' | 'danger' | 'info' | 'neutral' =>
  ({ ACTIVE: 'success', VALID: 'success', PENDING: 'info', EXPIRING: 'warning', EXPIRED: 'danger', CLOSED: 'neutral', CANCELLED: 'neutral', NONE: 'neutral' } as const)[state as 'ACTIVE'] ?? 'neutral'

export const stateLabel = (state: string) => (state === 'NONE' ? 'No expiry' : state.charAt(0) + state.slice(1).toLowerCase())
