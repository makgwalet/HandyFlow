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

// ── Business calendar ──────────────────────────────────────────────────────

export const DAY_CODES = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN']
export const DAY_LABELS: Record<string, string> = { MON: 'Mon', TUE: 'Tue', WED: 'Wed', THU: 'Thu', FRI: 'Fri', SAT: 'Sat', SUN: 'Sun' }

export interface Holiday { date: string; name: string }
export interface BusinessCalendar {
  timeZone: string; workStart: string; workEnd: string; workDays: string[]
  useBusinessHours: boolean; holidays: Holiday[]
}

/** Message for the calendar form, or null when it can be saved (mirrors the server). */
export function validateCalendar(c: BusinessCalendar): string | null {
  if (!c.timeZone.trim()) return 'Enter a time zone, for example Africa/Johannesburg.'
  if (!/^\d{2}:\d{2}$/.test(c.workStart) || !/^\d{2}:\d{2}$/.test(c.workEnd)) return 'Enter working hours as 08:00 and 17:00.'
  if (c.workEnd <= c.workStart) return 'Work must end after it starts.'
  if (c.workDays.length === 0) return 'Choose at least one working day.'
  if (c.holidays.length > 200) return 'There can be at most 200 holidays.'
  const seen = new Set<string>()
  for (const h of c.holidays) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(h.date)) return 'Every holiday needs a date.'
    if (!h.name.trim()) return 'Every holiday needs a name.'
    if (h.name.trim().length > 120) return 'Holiday names can be at most 120 characters.'
    if (seen.has(h.date)) return `${h.date} is listed twice.`
    seen.add(h.date)
  }
  return null
}

/** Toggles a day in the working-day list, keeping Monday-to-Sunday order. */
export function toggleDay(days: string[], day: string): string[] {
  const next = days.includes(day) ? days.filter(d => d !== day) : [...days, day]
  return DAY_CODES.filter(d => next.includes(d))
}

/** Time left on a ticket's SLA clock in plain words ("2h left", "3h overdue"). */
export function dueLabel(dueAt: string | null | undefined, nowMs: number = Date.now()): string {
  if (!dueAt) return '—'
  const hrs = Math.round((new Date(dueAt).getTime() - nowMs) / 3_600_000)
  if (hrs < 0) return `${Math.abs(hrs)}h overdue`
  if (hrs < 24) return `${hrs}h left`
  return `${Math.round(hrs / 24)}d left`
}
