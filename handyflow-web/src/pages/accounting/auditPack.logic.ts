/** The financial audit pack: a ZIP of schedules for a period, each run recorded so it can be checked again later. Pure helpers. */

export const MAX_DAYS = 731

export interface PackRun {
  id: string; engagementId: string | null; from: string; to: string; generatedBy: string | null
  generatedAt: string; packSha256: string; fileCount: number
}
export interface PackVerification { matches: boolean; storedSha256: string; currentSha256: string; changedFiles: string[] }

const dayNumber = (iso: string) => Date.UTC(+iso.slice(0, 4), +iso.slice(5, 7) - 1, +iso.slice(8, 10)) / 86_400_000

/** The same checks the server makes, so the person is told before waiting for a pack. */
export function periodProblem(from: string, to: string): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to)) return "Choose the period to audit"
  if (to < from) return "The period must end on or after the day it starts"
  if (dayNumber(to) - dayNumber(from) > MAX_DAYS) return "A pack covers at most two years"
  return null
}

export function packFileName(from: string, to: string): string { return `audit-pack-${from}-to-${to}.zip` }

/** The first and last characters of a hash, enough to compare by eye. */
export function shortHash(h: string): string { return h.length > 16 ? `${h.slice(0, 8)}…${h.slice(-8)}` : h }

export function verificationText(v: PackVerification): string {
  if (v.matches) return "The books still produce exactly the same pack."
  const files = v.changedFiles.length === 0 ? "" : ` Changed: ${v.changedFiles.join(", ")}.`
  return `The books have changed since this pack was made.${files}`
}
