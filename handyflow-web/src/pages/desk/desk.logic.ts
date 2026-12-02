// Pure helpers for the staff Desk screens (priority matrix, labels, portal link).

export type Level = 'LOW' | 'MEDIUM' | 'HIGH'
export interface MatrixCell { impact: string; urgency: string; priority: string }

export const LEVELS: Level[] = ['HIGH', 'MEDIUM', 'LOW']
export const PRIORITIES = ['URGENT', 'HIGH', 'NORMAL', 'LOW']

export const PROFILE_LABELS: Record<string, string> = {
  BUSINESS_HELPDESK: 'Business helpdesk',
  IT_ESM: 'IT and enterprise service management',
}

export const TYPE_LABELS: Record<string, string> = {
  INCIDENT: 'Incident', SERVICE_REQUEST: 'Service request', ENQUIRY: 'Enquiry', COMPLAINT: 'Complaint',
  INTERNAL: 'Internal', MAINTENANCE: 'Maintenance', VENDOR_QUERY: 'Vendor query', ACCESS: 'Access',
}

export const typeLabel = (t: string | null | undefined) => (t ? TYPE_LABELS[t] ?? t : '—')
export const levelLabel = (l: string | null | undefined) => (l ? l.charAt(0) + l.slice(1).toLowerCase() : '—')

/** The grid priority for impact x urgency, or null while either is not chosen. */
export function matrixPriority(grid: MatrixCell[] | undefined, impact: string, urgency: string): string | null {
  if (!impact || !urgency || !grid) return null
  return grid.find(c => c.impact === impact && c.urgency === urgency)?.priority ?? null
}

/** Whether a chosen priority differs from the calculated one, so a reason is needed (mirrors the server). */
export function needsOverrideReason(calculated: string | null, chosen: string): boolean {
  return calculated !== null && chosen !== calculated
}

/** Message for the create form, or null when it can be sent. */
export function validateClassification(impact: string, urgency: string, calculated: string | null, chosen: string, reason: string): string | null {
  if (!!impact !== !!urgency) return 'Choose both impact and urgency, or neither.'
  if (needsOverrideReason(calculated, chosen) && !reason.trim()) {
    return `The grid gives ${calculated}. Write a reason to use ${chosen} instead.`
  }
  return null
}

/** The public address customers use to log a request, or null when the company has no slug. */
export function portalSubmitUrl(origin: string, slug: string | null | undefined): string | null {
  const s = (slug ?? '').trim()
  return s ? `${origin.replace(/\/+$/, '')}/support/new/${encodeURIComponent(s)}` : null
}
