import type { ExceptionItem } from "../../types/payExceptions.types"

export type ExceptionFilter = "attention" | "explained" | "all"

/** The shortest reason the bureau accepts; keep in step with the server. */
export const MIN_REASON = 5

export function reasonProblem(note: string): string | null {
  return note.trim().length < MIN_REASON ? "Say why this is fine, in a few words, so the reviewer can see the reason." : null
}

export function filterExceptions(items: ExceptionItem[], filter: ExceptionFilter, consultant: string): ExceptionItem[] {
  return items.filter(i => {
    if (consultant === "none" ? i.consultantUserId : consultant !== "all" && i.consultantUserId !== consultant) return false
    if (filter === "attention") return i.status === "OPEN" || i.severity === "BLOCK"
    if (filter === "explained") return i.status === "EXPLAINED"
    return true
  })
}

/** People who look after at least one client with an exception, for the consultant filter. */
export function consultantsOf(items: ExceptionItem[]): { id: string; name: string }[] {
  const seen = new Map<string, string>()
  for (const i of items) if (i.consultantUserId) seen.set(i.consultantUserId, i.consultantName ?? "Unnamed")
  return [...seen].map(([id, name]) => ({ id, name })).sort((a, b) => a.name.localeCompare(b.name))
}
