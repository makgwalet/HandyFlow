// Wording for the usage screen. Counts only; nothing is limited.

export interface UsagePoint { date: string; activeClients: number; staffUsers: number; portalUsers: number; activeAgreements: number; smsMonth: number; quotesMonth: number }
export interface UsageMonth { month: string; days: number; peakActiveClients: number; peakStaffUsers: number; peakPortalUsers: number; peakActiveAgreements: number; smsSent: number; quotes: number }

const NAMES = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

/** "2027-02" becomes "February 2027". */
export function monthLabel(ym: string): string {
  const [y, m] = ym.split("-")
  const i = Number(m) - 1
  return NAMES[i] ? `${NAMES[i]} ${y}` : ym
}

/** How the peak number of clients moved since the month before, or "" when there is nothing to compare. */
export function changeText(now: number, before: number | undefined): string {
  if (before === undefined) return ""
  const d = now - before
  if (d === 0) return "no change"
  return d > 0 ? `up ${d}` : `down ${-d}`
}
