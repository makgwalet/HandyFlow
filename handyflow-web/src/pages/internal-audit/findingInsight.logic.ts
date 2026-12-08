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
