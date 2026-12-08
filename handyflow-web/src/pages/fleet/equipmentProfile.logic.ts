// Rules for the equipment profile panel: the asset class, service interval, hour meters. Mirrors the server's checks so the person is told early.
export const ASSET_CLASSES: [string, string][] = [
  ["ROAD_VEHICLE", "Road vehicle"], ["HEAVY_VEHICLE", "Heavy vehicle"], ["TRACTOR", "Tractor"], ["PLANT", "Plant"],
  ["TRAILER", "Trailer"], ["FORKLIFT", "Forklift"], ["SPECIALISED", "Specialised"],
]
const HOURS_BASED = new Set(["TRACTOR", "PLANT", "FORKLIFT", "SPECIALISED"])
export const isHoursBased = (assetClass: string): boolean => HOURS_BASED.has(assetClass)

export interface ProfileForm {
  assetClass: string; operatingRatePerHour: string; targetHoursPerDay: string; serviceIntervalHours: string; lastServiceHours: string
  siteName: string; axleConfiguration: string; operatorCompetency: string; notes: string
}
export interface ProfileSource {
  configured: boolean; assetClass: string | null; operatingRatePerHour: number | null; targetHoursPerDay: number | null; serviceIntervalHours: number | null
  lastServiceHours: number | null; siteName: string | null; axleConfiguration: string | null; operatorCompetency: string | null; notes: string | null
}
const n = (v: number | null | undefined) => (v === null || v === undefined ? "" : String(v))
const t = (v: string | null | undefined) => v ?? ""

export const profileFormOf = (p: ProfileSource): ProfileForm => ({
  assetClass: p.configured && p.assetClass ? p.assetClass : "TRACTOR", operatingRatePerHour: n(p.operatingRatePerHour), targetHoursPerDay: n(p.targetHoursPerDay),
  serviceIntervalHours: n(p.serviceIntervalHours), lastServiceHours: n(p.lastServiceHours), siteName: t(p.siteName), axleConfiguration: t(p.axleConfiguration),
  operatorCompetency: t(p.operatorCompetency), notes: t(p.notes),
})

const blank = (v: string) => v.trim() === ""
const num = (v: string) => Number(v)
const bad = (v: string) => !blank(v) && !Number.isFinite(num(v))

export function profileProblem(f: ProfileForm): string | null {
  if (bad(f.operatingRatePerHour) || (!blank(f.operatingRatePerHour) && num(f.operatingRatePerHour) < 0)) return "The operating rate must be an amount of zero or more."
  if (bad(f.targetHoursPerDay) || (!blank(f.targetHoursPerDay) && (num(f.targetHoursPerDay) < 0.5 || num(f.targetHoursPerDay) > 24))) return "Target hours per day must be between 0.5 and 24."
  if (bad(f.serviceIntervalHours) || (!blank(f.serviceIntervalHours) && (num(f.serviceIntervalHours) <= 0 || !Number.isInteger(num(f.serviceIntervalHours))))) return "The service interval must be a whole number of hours above zero."
  if (bad(f.lastServiceHours) || (!blank(f.lastServiceHours) && num(f.lastServiceHours) < 0)) return "Hours at last service must be zero or more."
  return null
}
const nul = (v: string) => (blank(v) ? null : num(v))
const str = (v: string) => (blank(v) ? null : v.trim())
export const profileBody = (f: ProfileForm) => ({
  assetClass: f.assetClass, operatingRatePerHour: nul(f.operatingRatePerHour), targetHoursPerDay: nul(f.targetHoursPerDay),
  serviceIntervalHours: nul(f.serviceIntervalHours), lastServiceHours: nul(f.lastServiceHours), siteName: str(f.siteName),
  axleConfiguration: str(f.axleConfiguration), operatorCompetency: str(f.operatorCompetency), notes: str(f.notes),
})

export interface MeterForm { engineHours: string; ptoHours: string; hydraulicHours: string }
export const emptyMeters = (): MeterForm => ({ engineHours: "", ptoHours: "", hydraulicHours: "" })

/** `current` is the last recorded engine hours. Meters only count up, and PTO / hydraulic hours cannot pass engine hours. */
export function meterProblem(f: MeterForm, current: number | null): string | null {
  const vals = [f.engineHours, f.ptoHours, f.hydraulicHours]
  if (vals.every(blank)) return "Enter at least one reading."
  if (vals.some(v => bad(v) || (!blank(v) && num(v) < 0))) return "Readings must be numbers of zero or more."
  if (!blank(f.engineHours) && current !== null && num(f.engineHours) < current) return `Engine hours cannot go down. The last reading was ${current}.`
  const engine = blank(f.engineHours) ? current : num(f.engineHours)
  if (engine !== null) {
    if (!blank(f.ptoHours) && num(f.ptoHours) > engine) return "PTO hours cannot be more than engine hours."
    if (!blank(f.hydraulicHours) && num(f.hydraulicHours) > engine) return "Hydraulic hours cannot be more than engine hours."
  }
  return null
}
export const meterBody = (f: MeterForm) => ({ engineHours: nul(f.engineHours), ptoHours: nul(f.ptoHours), hydraulicHours: nul(f.hydraulicHours) })

/** A short, plain line about where the asset is on its service interval. */
export function serviceLine(p: { serviceIntervalHours: number | null; hoursUntilService: number | null; dueByHours: boolean; dueForService: boolean }): string {
  if (p.serviceIntervalHours === null) return "No hour-based service interval set."
  if (p.hoursUntilService === null) return `Service every ${p.serviceIntervalHours} hours.`
  if (p.hoursUntilService < 0) return `Service overdue by ${Math.abs(p.hoursUntilService)} hours.`
  if (p.dueByHours) return "Service is due now."
  return `Next service in ${p.hoursUntilService} hours.${p.dueForService ? " Due by km or date." : ""}`
}
