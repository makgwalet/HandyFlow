// Methodology screens: wording and the checks the server applies. The server decides. Standard references are the company's own text, not a claim of conformity.

export interface VersionRow { id: string; label: string; title: string; summary: string | null; status: string; requirements: number; createdBy: string | null; publishedAt: string | null; retiredAt: string | null }
export interface ItemRow { id: string; reference: string; title: string; requirement: string | null; standardReference: string | null; stage: string; sortOrder: number }
export interface VersionView { version: VersionRow; items: ItemRow[] }
export interface CheckRow { itemId: string; reference: string; title: string; requirement: string | null; standardReference: string | null; stage: string; outcome: string | null; note: string | null; checkedBy: string | null; checkedAt: string | null }
export interface Progress { total: number; done: number; notApplicable: number; deviations: number; open: number; percentRecorded: number }
export interface EngagementMethodology { engagementId: string; version: VersionRow | null; items: CheckRow[]; progress: Progress; pinned: boolean }

export const STAGES = ["PLANNING", "FIELDWORK", "REPORTING", "CLOSURE"] as const
const STAGE_LABEL: Record<string, string> = { PLANNING: "Planning", FIELDWORK: "Fieldwork", REPORTING: "Reporting", CLOSURE: "Closure" }
export const stageLabel = (s: string) => STAGE_LABEL[s] ?? s

const STATUS_LABEL: Record<string, string> = { DRAFT: "Draft", PUBLISHED: "Published", RETIRED: "Retired" }
export const versionStatusLabel = (s: string) => STATUS_LABEL[s] ?? s
export const canEditVersion = (v: { status: string }) => v.status === "DRAFT"
export const canPublish = (v: VersionRow) => v.status === "DRAFT" && v.requirements > 0

export const OUTCOMES = ["DONE", "NOT_APPLICABLE", "DEVIATION"] as const
const OUTCOME_LABEL: Record<string, string> = { DONE: "Done", NOT_APPLICABLE: "Not applicable", DEVIATION: "Deviation", OPEN: "Not recorded" }
export const outcomeLabel = (o: string | null | undefined) => OUTCOME_LABEL[o ?? "OPEN"] ?? String(o)
export const MIN_NOTE = 10, MAX_NOTE = 500
export const noteRequired = (outcome: string) => outcome === "NOT_APPLICABLE" || outcome === "DEVIATION"
export const noteProblem = (outcome: string, note: string): string | null => {
  const n = note.trim().length
  if (noteRequired(outcome)) return n < MIN_NOTE || n > MAX_NOTE ? `Give a reason of ${MIN_NOTE} to ${MAX_NOTE} characters.` : null
  return n > MAX_NOTE ? `The note can be up to ${MAX_NOTE} characters.` : null
}

export const itemProblem = (reference: string, title: string): string | null =>
  !reference.trim() ? "Give a reference." : reference.trim().length > 30 ? "The reference can be up to 30 characters." : !title.trim() ? "Give a title." : null
export const versionProblem = (label: string, title: string): string | null =>
  !label.trim() ? "Give a version label." : label.trim().length > 30 ? "The label can be up to 30 characters." : !title.trim() ? "Give a title." : null

export const progressText = (p: Progress) =>
  p.total === 0 ? "No requirements." : `${p.total - p.open} of ${p.total} recorded (${p.done} done, ${p.notApplicable} not applicable, ${p.deviations} deviation${p.deviations === 1 ? "" : "s"})`

/** Requirements grouped by stage in the order of the audit, empty stages left out. */
export function byStage<T extends { stage: string }>(items: T[]): { stage: string; items: T[] }[] {
  return STAGES.map(s => ({ stage: s, items: items.filter(i => i.stage === s) })).filter(g => g.items.length > 0)
}
