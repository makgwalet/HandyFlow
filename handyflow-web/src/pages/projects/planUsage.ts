// How a plan limit is worded on the Projects settings screen.
export interface PlanLimit { key: string; label: string; limit: number | null; used: number; status: string; enforced: boolean }

export function limitText(l: Pick<PlanLimit, 'limit' | 'used' | 'label'>): string {
  return l.limit == null ? `${l.used} ${l.label}, no limit` : `${l.used} of ${l.limit} ${l.label}`
}

export const STATUS_WORDS: Record<string, string> = {
  NO_LIMIT: '', OK: '', NEAR: 'Nearly at the limit', AT_LIMIT: 'At the limit', OVER: 'Over the limit',
}

/** 0 to 100, for the bar. No limit shows an empty bar. */
export function percentUsed(used: number, limit: number | null): number {
  if (limit == null || limit <= 0) return 0
  return Math.min(100, Math.round((used / limit) * 100))
}

/** What switching "limit projects to their members" does, in a sentence for the confirmation. */
export function restrictionConsequence(turnOn: boolean): string {
  return turnOn
    ? 'People will only see projects they have been added to. Administrators still see all of them. Anyone not yet added to a project will lose sight of it until they are.'
    : 'Everyone with Projects access will see every project, and project roles stop limiting what they can see.'
}

export const WEEK = [['MON', 'Mon'], ['TUE', 'Tue'], ['WED', 'Wed'], ['THU', 'Thu'], ['FRI', 'Fri'], ['SAT', 'Sat'], ['SUN', 'Sun']] as const

export function toggleDay(csv: string, day: string): string {
  const set = new Set(csv.split(',').map(s => s.trim()).filter(Boolean))
  if (set.has(day)) set.delete(day); else set.add(day)
  return WEEK.map(([k]) => k).filter(k => set.has(k)).join(',')
}
