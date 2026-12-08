// Root cause, repeat findings and the severity guide on the finding screens. The server decides; this only words things and saves round trips.

export interface Suggestion { id: string; title: string; engagementName: string; status: string; sameArea: boolean; score: number }
export interface RepeatOf { id: string; title: string; engagementName: string; status: string }
export interface Insight { findingId: string; rootCauseCategory: string | null; repeatOf: RepeatOf | null; timesRepeated: number }
export interface Guide { categories: Record<string, string>; severity: Record<string, string> }

/** A title this short gives meaningless matches, so the screen waits for a little more. */
export const MIN_TITLE_FOR_SUGGESTIONS = 8
export const canSuggest = (title: string) => title.trim().length >= MIN_TITLE_FOR_SUGGESTIONS

export const categoryLabel = (c: string | null | undefined) => (c ? c.charAt(0) + c.slice(1).toLowerCase() : "Not set")

export const repeatText = (i: Insight | undefined): string | null => {
  if (!i?.repeatOf) return null
  const n = i.timesRepeated
  return `Repeats "${i.repeatOf.title}" (${i.repeatOf.engagementName})${n > 1 ? `, raised ${n + 1} times in a row` : ""}`
}

/** What to save after a finding is raised, or null when nothing was chosen. */
export const insightToSave = (category: string, repeatOf: string): { rootCauseCategory: string | null; repeatOfFindingId: string | null } | null =>
  category || repeatOf ? { rootCauseCategory: category || null, repeatOfFindingId: repeatOf || null } : null

export const matchText = (s: Suggestion) => `${Math.round(s.score * 100)}% match${s.sameArea ? ", same audit area" : ""}`

export interface InsightCount { category: string; findings: number }
export interface InsightSummary { rootCauses: InsightCount[]; uncategorised: number; repeatFindings: number; repeatChains: number }

export interface CauseRow { category: string; findings: number; pct: number }
/** Bars for the root-cause panel: share of the categorised findings, largest first. */
export const causeRows = (s: InsightSummary): CauseRow[] => {
  const total = s.rootCauses.reduce((n, c) => n + c.findings, 0)
  return [...s.rootCauses].sort((a, b) => b.findings - a.findings || a.category.localeCompare(b.category))
    .map(c => ({ category: c.category, findings: c.findings, pct: total ? Math.round((c.findings / total) * 100) : 0 }))
}
export const hasAnyInsight = (s: InsightSummary) => s.rootCauses.length > 0 || s.repeatFindings > 0
export const repeatSummaryText = (s: InsightSummary) =>
  s.repeatFindings === 0 ? "No findings are linked as repeats yet." : `${s.repeatFindings} finding${s.repeatFindings === 1 ? " repeats" : "s repeat"} an earlier one, across ${s.repeatChains} earlier finding${s.repeatChains === 1 ? "" : "s"}.`

/** What to send when editing an existing finding. Unlike insightToSave, clearing both fields is a real change. Null when nothing differs from what is saved. */
export const insightEdit = (saved: Insight | undefined, category: string, repeatOf: string): { rootCauseCategory: string | null; repeatOfFindingId: string | null } | null => {
  const wasCat = saved?.rootCauseCategory ?? "", wasRepeat = saved?.repeatOf?.id ?? ""
  if (wasCat === category && wasRepeat === repeatOf) return null
  return { rootCauseCategory: category || null, repeatOfFindingId: repeatOf || null }
}

