// Pure helpers for choosing the evidence that goes with a handover and for reading the frozen package.
export interface CaseEvidence { id: string; fileName: string; evidenceType: string; contentType?: string; fileSizeBytes?: number; createdAt?: string }

export function toggleId(selected: string[], id: string): string[] {
  return selected.includes(id) ? selected.filter(x => x !== id) : [...selected, id]
}
export const sameSelection = (a: string[], b: string[]) => a.length === b.length && [...a].sort().every((x, i) => x === [...b].sort()[i])

/** Ids that are chosen on the handover but no longer on the case's evidence list (for example, removed since). */
export const missingFromCase = (selected: string[], available: CaseEvidence[]) => selected.filter(id => !available.some(e => e.id === id))

export function sizeText(bytes?: number): string {
  if (bytes == null) return ""
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

/** The package as readable text. The server sends JSON; a string is parsed first. Anything unreadable is shown as it came. */
export function prettyPackage(body: unknown): string {
  try {
    const v = typeof body === "string" ? JSON.parse(body) : body
    return JSON.stringify(v, null, 2)
  } catch {
    return String(body ?? "")
  }
}

/** The state of the list the user is choosing from, in words. */
export const evidenceHint = (count: number) => (count === 0 ? "This case has no evidence yet. Attach documents on the case first." : "Tick the documents that support the handover. Legal Practice will be given their references.")
