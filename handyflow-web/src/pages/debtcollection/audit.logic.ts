// Pure helpers for the case history panel.

export type Source = "CASE" | "NOTICE" | "HANDOVER" | "PROMISE"
export interface AuditEvent { id: string; source?: Source; eventType: string; detail: string | null; actorUserName: string | null; createdAt: string }

export const EVENT_LABEL: Record<string, string> = {
  CASE_OPENED: "Case opened", CASE_CLOSED: "Case closed", CASE_DELETED: "Case deleted", WRITTEN_OFF: "Written off",
  STATUS_CHANGED: "Status changed", ASSIGNED: "Assigned", ALLOCATED: "Allocated automatically", ALLOCATION_OVERRIDE: "Allocation overridden",
  NEXT_ACTION_SCHEDULED: "Next action scheduled", NOTES_UPDATED: "Notes edited", BALANCE_REFRESHED: "Balance refreshed",
  INVOICE_LINKED: "Invoice linked", INVOICE_UNLINKED: "Invoice unlinked", CONTRACT_LINKED: "Contract linked",
  PAYMENT_RECORDED: "Payment recorded", PAYMENT_REVERSED: "Payment reversed", FEE_CHARGED: "Fee charged", FEES_WAIVED: "Fees waived",
  DISPUTE_OPENED: "Dispute opened", DISPUTE_IN_REVIEW: "Dispute taken into review", DISPUTE_ASSIGNED: "Dispute owner changed", DISPUTE_RESOLVED: "Dispute resolved",
}

const NOTICE_LABEL: Record<string, string> = { RECORDED: "Notice recorded", DELIVERY_RECORDED: "Notice delivery recorded", REVIEWED: "Notice reviewed", SYNCED_FROM_COMMUNICATION: "Notice updated from the letter sent" }
const HANDOVER_LABEL: Record<string, string> = { CREATED: "Handover started", DRAFT_UPDATED: "Handover draft changed", SUBMITTED: "Handover submitted", APPROVED: "Handover approved", CANCELLED: "Handover cancelled", RETURNED: "Handover returned", TRANSFERRED: "Handed over to the lawyer", LEGAL_STATUS: "Legal status updated", PRESCRIPTION_REVIEWED: "Time-bar review recorded" }
const PROMISE_LABEL: Record<string, string> = { PROPOSED: "Promise to pay recorded", ACCEPTED: "Promise to pay accepted", RECEIPT_RECORDED: "Payment against a promise recorded", KEPT: "Promise kept", PARTIALLY_KEPT: "Promise partly kept", BROKEN: "Promise broken", RECOVERED_AFTER_BREAK: "Paid after a broken promise", CANCELLED: "Promise cancelled", SERIES_NEXT: "Next promise in the series created" }
const BY_SOURCE: Record<string, Record<string, string>> = { NOTICE: NOTICE_LABEL, HANDOVER: HANDOVER_LABEL, PROMISE: PROMISE_LABEL }

/** A readable label; an event type this screen does not know is shown as plain words rather than hidden. */
export function eventLabel(type: string, source?: string): string {
  const known = (source && BY_SOURCE[source]?.[type]) || (!source || source === "CASE" ? EVENT_LABEL[type] : undefined)
  if (known) return known
  const words = type.toLowerCase().replace(/_/g, " ")
  return words.charAt(0).toUpperCase() + words.slice(1)
}

export const actorLabel = (e: AuditEvent) => e.actorUserName?.trim() || "System"

/** Newest first, whatever order the server sent. Equal times keep the server order. */
export function newestFirst(events: AuditEvent[]): AuditEvent[] {
  return events.map((e, i) => ({ e, i })).sort((a, b) => b.e.createdAt.localeCompare(a.e.createdAt) || a.i - b.i).map(x => x.e)
}

/** Keeps events whose label, detail or actor contains the text. */
export function filterEvents(events: AuditEvent[], text: string): AuditEvent[] {
  const t = text.trim().toLowerCase()
  if (!t) return events
  return events.filter(e => [eventLabel(e.eventType, e.source), e.detail ?? "", actorLabel(e)].some(s => s.toLowerCase().includes(t)))
}
