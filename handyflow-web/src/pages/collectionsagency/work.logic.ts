// Pure helpers for the agency "My work" list: wording and grouping. The ranking itself is done on the server.
export type WorkReason = "DISPUTE_OPEN" | "PROMISE_BROKEN" | "PROMISE_DUE" | "NEVER_CONTACTED" | "NO_RECENT_CONTACT"
export interface WorkItem { accountId: string; clientId: string; debtorName: string; accountReference: string | null; balance: number; reason: WorkReason; detail: string; otherReasons: WorkReason[]; collectorId: string | null }
export interface WorkOverview { items: WorkItem[]; total: number; truncated: boolean; mine: boolean; hasCollectorProfile: boolean }

const LABELS: Record<WorkReason, string> = {
  DISPUTE_OPEN: "Open dispute",
  PROMISE_BROKEN: "Broken promise",
  PROMISE_DUE: "Promise due",
  NEVER_CONTACTED: "Not yet contacted",
  NO_RECENT_CONTACT: "No recent contact",
}
export const reasonLabel = (r: WorkReason) => LABELS[r] ?? r
const ORDER: WorkReason[] = ["DISPUTE_OPEN", "PROMISE_BROKEN", "PROMISE_DUE", "NEVER_CONTACTED", "NO_RECENT_CONTACT"]

/** Groups the items by reason in the order of urgency; empty groups are left out. */
export function groupByReason(items: WorkItem[]): { reason: WorkReason; label: string; items: WorkItem[] }[] {
  return ORDER.map(reason => ({ reason, label: reasonLabel(reason), items: items.filter(i => i.reason === reason) })).filter(g => g.items.length > 0)
}

export function emptyMessage(o: WorkOverview | undefined): string {
  if (!o) return ""
  if (o.mine && !o.hasCollectorProfile) return "Your user is not linked to a collector profile, so there are no accounts assigned to you. Show all accounts instead, or ask an administrator to link your user on the Collectors page."
  return o.mine ? "Nothing needs your attention right now." : "Nothing needs attention right now."
}

export function truncationNote(o: WorkOverview | undefined): string | null {
  return o && o.truncated ? `Showing the first ${o.items.length} of ${o.total}. The most urgent come first.` : null
}
