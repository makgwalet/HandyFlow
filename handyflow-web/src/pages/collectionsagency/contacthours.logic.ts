// Pure helpers for the agency contact-hours screen.

export interface ContactRule {
  enabled: boolean; earliestHour: number; latestHour: number; allowSunday: boolean
  zone: string; sourceNote: string | null; verifiedByCounsel: boolean
}

export const DEFAULT_RULE: ContactRule = {
  enabled: false, earliestHour: 6, latestHour: 21, allowSunday: false, zone: "Africa/Johannesburg", sourceNote: null, verifiedByCounsel: false,
}

export function hourLabel(h: number): string {
  if (h === 24) return "midnight"
  return `${String(h).padStart(2, "0")}:00`
}

/** Why the rule cannot be saved, or null. */
export function ruleProblem(r: ContactRule): string | null {
  if (!Number.isInteger(r.earliestHour) || r.earliestHour < 0 || r.earliestHour > 23) return "The earliest hour must be a whole number from 0 to 23."
  if (!Number.isInteger(r.latestHour) || r.latestHour < 1 || r.latestHour > 24) return "The latest hour must be a whole number from 1 to 24."
  if (r.earliestHour >= r.latestHour) return "The earliest hour must be before the latest hour."
  if (r.zone.trim() === "") return "Enter the time zone, for example Africa/Johannesburg."
  if (r.enabled && (r.sourceNote ?? "").trim() === "") return "Say where these hours come from before switching the rule on."
  return null
}

/** One-line description of the rule as it stands. */
export function ruleSummary(r: ContactRule): string {
  if (!r.enabled) return "The rule is off. Contacts are not checked."
  const sunday = r.allowSunday ? "Sundays are allowed." : "No contact on Sundays."
  return `Contact is allowed from ${hourLabel(r.earliestHour)} to ${hourLabel(r.latestHour)} (${r.zone}). ${sunday}`
}

export function timeLabel(t: string | null | undefined): string {
  return t ? t.slice(0, 5) : ""
}
