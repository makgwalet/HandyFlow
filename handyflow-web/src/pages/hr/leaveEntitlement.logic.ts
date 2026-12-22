// src/pages/hr/leaveEntitlement.logic.ts
//
// Leave entitlement figures: the company's, and a person's own. Blank means "use the next level" (the company's, then the standard).
export const STANDARD_NOTE = "Blank means the standard: 15 annual days a year, 30 sick days in 36 months, 3 family responsibility days."
export const MAX_ANNUAL = 60
export const MAX_SICK = 180
export const MAX_FAMILY = 30

export interface Figures { annualDays: string; sickDays: string; familyDays: string }
export interface CompanyEntitlement { annualDays: number | null; sickDays: number | null; familyDays: number | null; countBySchedule: boolean; setAt?: string | null }
export interface PersonEntitlement {
  employeeId: string; employeeName: string; annualDays: number | null; sickDays: number | null; familyDays: number | null
  inForceAnnual: number; inForceSick: number; inForceFamily: number
}
export interface EntitlementView { company: CompanyEntitlement; people: PersonEntitlement[]; note?: string }

export const canSetEntitlement = (permissions: string[]) => permissions.includes("HR_MANAGE")

const show = (n: number | null | undefined) => (n == null ? "" : String(n))
export const figuresOf = (c: { annualDays: number | null; sickDays: number | null; familyDays: number | null } | undefined): Figures =>
  ({ annualDays: show(c?.annualDays), sickDays: show(c?.sickDays), familyDays: show(c?.familyDays) })

function one(what: string, v: string, max: number): string | null {
  const t = v.trim()
  if (t === "") return null
  const n = Number(t)
  if (!Number.isFinite(n) || n <= 0) return `${what} days must be more than zero. Leave it blank to use the standard.`
  if (n > max) return `${what} days cannot be more than ${max}.`
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return `${what} days can have at most two decimals.`
  return null
}

export function figuresProblem(f: Figures, reason: string): string | null {
  return one("Annual leave", f.annualDays, MAX_ANNUAL) ?? one("Sick leave", f.sickDays, MAX_SICK) ?? one("Family responsibility leave", f.familyDays, MAX_FAMILY)
    ?? (reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null)
}

const num = (v: string) => (v.trim() === "" ? null : Number(v.trim()))

export const companyBody = (f: Figures, countBySchedule: boolean, reason: string) =>
  ({ annualDays: num(f.annualDays), sickDays: num(f.sickDays), familyDays: num(f.familyDays), countBySchedule, reason: reason.trim() })
export const personBody = (f: Figures, reason: string) =>
  ({ annualDays: num(f.annualDays), sickDays: num(f.sickDays), familyDays: num(f.familyDays), reason: reason.trim() })

export const unchangedFigures = (a: Figures, b: Figures) => a.annualDays.trim() === b.annualDays.trim() && a.sickDays.trim() === b.sickDays.trim() && a.familyDays.trim() === b.familyDays.trim()

export const SCHEDULE_HINT =
  "Off: leave days are counted Monday to Friday. On: they follow the work schedule assigned to each person (so a Saturday worker's Saturday counts); people with no schedule assigned stay Monday to Friday. " +
  "It applies to leave requested from then on; leave already requested is not recounted."

export function summaryLine(c: CompanyEntitlement): string {
  const f = (n: number | null, d: number) => (n == null ? `${d} (standard)` : String(n))
  return `Annual ${f(c.annualDays, 15)}, sick ${f(c.sickDays, 30)}, family ${f(c.familyDays, 3)}. Leave days ${c.countBySchedule ? "follow each person's work schedule" : "are counted Monday to Friday"}.`
}
