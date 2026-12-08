// The combined assurance map: who gives assurance over each audit area. It records what people say and does not judge it. The server decides.

export interface ProviderRow { id: string; line: string; provider: string; activity: string; lastDone: string | null; everyMonths: number | null; note: string | null; overdue: boolean; undated: boolean }
export interface AreaRow { universeEntryId: string; name: string; risk: string | null; lines: string[]; providers: ProviderRow[]; flags: string[] }
export interface AssuranceMap { areas: AreaRow[]; summary: { areas: number; noAssurance: number; firstLineOnly: number; overdue: number; highRiskWithoutIndependent: number }; notice: string }

export const LINES = ["FIRST", "SECOND", "THIRD", "EXTERNAL"] as const
const LINE_LABELS: Record<string, string> = { FIRST: "First line (management)", SECOND: "Second line (risk and compliance)", THIRD: "Third line (internal audit)", EXTERNAL: "External" }
export const lineLabel = (l: string) => LINE_LABELS[l] ?? l
const SHORT: Record<string, string> = { FIRST: "1st", SECOND: "2nd", THIRD: "3rd", EXTERNAL: "External" }
export const linesText = (lines: string[]) => (lines.length === 0 ? "None" : lines.map(l => SHORT[l] ?? l).join(", "))

const FLAGS: Record<string, string> = {
  NO_ASSURANCE: "Nobody listed", ONLY_FIRST_LINE: "Only management's own checks", OVERDUE: "An activity is past its stated frequency",
  HIGH_RISK_NO_INDEPENDENT: "Rated high with no third line or external provider",
}
export const flagText = (f: string) => FLAGS[f] ?? f

export const providerProblem = (line: string, provider: string, activity: string, lastDone: string, every: string, today: string): string | null => {
  if (!(LINES as readonly string[]).includes(line)) return "Choose the line."
  if (provider.trim().length < 2) return "Name who gives the assurance."
  if (activity.trim().length < 5) return "Say what they do (at least 5 characters)."
  if (lastDone && lastDone > today) return "The last time it was done cannot be in the future."
  if (every.trim()) { const n = Number(every); if (!Number.isInteger(n) || n < 1 || n > 60) return "How often must be 1 to 60 months." }
  return null
}

export const providerText = (p: ProviderRow) => {
  const when = p.lastDone ? `last done ${p.lastDone}` : "no date"
  const freq = p.everyMonths ? `, every ${p.everyMonths} month${p.everyMonths === 1 ? "" : "s"}` : ""
  return `${lineLabel(p.line).split(" (")[0]}: ${p.provider} – ${p.activity} (${when}${freq})${p.overdue ? ", overdue" : ""}`
}

export const summaryText = (m: AssuranceMap) => {
  const s = m.summary
  const parts: string[] = []
  if (s.noAssurance) parts.push(`${s.noAssurance} with nobody listed`)
  if (s.firstLineOnly) parts.push(`${s.firstLineOnly} with only management's checks`)
  if (s.overdue) parts.push(`${s.overdue} with an overdue activity`)
  if (s.highRiskWithoutIndependent) parts.push(`${s.highRiskWithoutIndependent} rated high with no independent provider`)
  return parts.length === 0 ? "Nothing to look at." : parts.join("; ") + "."
}

/** Areas to look at first. */
export const orderAreas = (areas: AreaRow[]) => [...areas].sort((a, b) => b.flags.length - a.flags.length || a.name.localeCompare(b.name))
