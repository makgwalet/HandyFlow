// Wording and arithmetic for the client list and overview: paging, bulk results, owner names.

export interface BulkFailure { clientId: string; client: string | null; message: string }
export interface BulkResult { done: number; failed: number; created: number; failures: BulkFailure[] }
export interface Staff { id: string; firstName?: string; lastName?: string; email?: string }

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`

export function staffName(s: Staff | undefined): string {
  if (!s) return ""
  const n = `${s.firstName ?? ""} ${s.lastName ?? ""}`.trim()
  return n || s.email || ""
}

export function ownerLabel(ownerId: string | null | undefined, staff: Staff[]): string {
  if (!ownerId) return "Nobody yet"
  return staffName(staff.find(s => s.id === ownerId)) || "Someone who is no longer listed"
}

export function bulkOwnerSummary(r: BulkResult): string {
  const done = `${plural(r.done, "client updated", "clients updated")}`
  return r.failed > 0 ? `${done}, ${r.failed} could not be changed.` : `${done}.`
}

export function bulkGenerateSummary(r: BulkResult): string {
  const done = `Deadlines worked out for ${plural(r.done, "client", "clients")}, ${plural(r.created, "new deadline", "new deadlines")} made`
  return r.failed > 0 ? `${done}. ${r.failed} need attention.` : `${done}.`
}

export interface PageInfo { number: number; totalPages: number; totalElements: number; size: number }

export function rangeText(p: PageInfo | undefined, shown: number): string {
  if (!p || p.totalElements === 0) return ""
  const from = p.number * p.size + 1
  return `${from}-${from + shown - 1} of ${p.totalElements}`
}

export const canPrev = (p: PageInfo | undefined) => !!p && p.number > 0
export const canNext = (p: PageInfo | undefined) => !!p && p.number + 1 < p.totalPages

/** Ticking all on screen: every id if not all are ticked yet, otherwise none. */
export function toggleAll(ids: string[], selected: Set<string>): Set<string> {
  return ids.every(i => selected.has(i)) ? new Set([...selected].filter(i => !ids.includes(i))) : new Set([...selected, ...ids])
}
