// src/pages/invoicing/recurringEdit.logic.ts
//
// Changing a running recurring schedule: what is checked before it is sent, and what is sent.
import type { LineItem, RecurringSchedule } from "./billing.logic"

export interface DetailsForm { title: string; notes: string; endDate: string; walkinName: string; walkinEmail: string; walkinPhone: string; review: boolean }
export interface LineForm { description: string; unit: string; quantity: string; unitPrice: string }

/** "2026-12-31" from the schedule's end instant, in South African time, or "" for none. */
export function dateInput(iso: string | null | undefined): string {
  if (!iso) return ""
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ""
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Johannesburg", year: "numeric", month: "2-digit", day: "2-digit" }).format(d)
}

export function detailsFrom(s: Pick<RecurringSchedule, "title" | "walkinClientName"> & { notes?: string | null; endDate?: string | null; walkinClientEmail?: string | null; walkinClientPhone?: string | null; reviewBeforeIssue?: boolean }): DetailsForm {
  return { title: s.title, notes: s.notes ?? "", endDate: dateInput(s.endDate), walkinName: s.walkinClientName ?? "", walkinEmail: s.walkinClientEmail ?? "", walkinPhone: s.walkinClientPhone ?? "", review: !!s.reviewBeforeIssue }
}

export function detailsError(f: DetailsForm, hasCustomer: boolean, startDate?: string | null): string | null {
  if (!f.title.trim()) return "Give the schedule a title."
  if (f.endDate && startDate && f.endDate <= dateInput(startDate)) return "The end date must be after the start date."
  if (!hasCustomer) {
    if (!f.walkinName.trim()) return "A walk-in client needs a name."
    if (f.walkinEmail.trim() && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(f.walkinEmail.trim())) return "That email address does not look right."
  }
  return null
}

/** The end of the chosen day in South African time, as the server wants it; nothing when no end is wanted. */
export function toDetailsPayload(f: DetailsForm, hasCustomer: boolean) {
  return {
    title: f.title.trim(),
    notes: f.notes.trim() || undefined,
    endDate: f.endDate ? new Date(`${f.endDate}T23:59:59+02:00`).toISOString() : undefined,
    reviewBeforeIssue: f.review,
    ...(hasCustomer ? {} : { walkinClientName: f.walkinName.trim(), walkinClientEmail: f.walkinEmail.trim() || undefined, walkinClientPhone: f.walkinPhone.trim() || undefined }),
  }
}

export interface NewScheduleForm {
  title: string; notes: string; frequency: string; customDays: string; startDate: string; endDate: string; review: boolean
  clientType: "existing" | "walkin"; customerId: string; walkinName: string; walkinEmail: string; walkinPhone: string
}

/** What the "new recurring schedule" page sends to create the schedule (its lines are added afterwards, one by one). */
export function newSchedulePayload(f: NewScheduleForm) {
  const body: Record<string, unknown> = {
    title: f.title, notes: f.notes || undefined, frequency: f.frequency,
    customIntervalDays: f.frequency === "CUSTOM" ? parseInt(f.customDays) : undefined,
    startDate: new Date(f.startDate).toISOString(),
    endDate: f.endDate ? new Date(f.endDate).toISOString() : undefined,
    reviewBeforeIssue: f.review || undefined,
  }
  if (f.clientType === "existing") body.customerId = f.customerId
  else { body.walkinClientName = f.walkinName; body.walkinClientEmail = f.walkinEmail || undefined; body.walkinClientPhone = f.walkinPhone || undefined }
  return body
}

export const lineFrom = (l: LineItem): LineForm => ({ description: l.description, unit: l.unit ?? "each", quantity: String(l.quantity), unitPrice: String(l.unitPrice) })

export function lineError(f: LineForm): string | null {
  if (!f.description.trim()) return "Give the line a description."
  if (!f.unit.trim()) return "Give the line a unit."
  if (!(Number(f.quantity) > 0)) return "The quantity must be above zero."
  if (f.unitPrice.trim() === "" || !(Number(f.unitPrice) >= 0)) return "Enter a price (it can be zero)."
  return null
}

export const toLinePayload = (f: LineForm) => ({ description: f.description.trim(), unit: f.unit.trim(), quantity: Number(f.quantity), unitPrice: Number(f.unitPrice) })

/** Whether a line differs from what is saved, so Save is only offered for a real change. */
export const lineChanged = (f: LineForm, l: LineItem) => { const o = lineFrom(l); return f.description !== o.description || f.unit !== o.unit || Number(f.quantity) !== Number(o.quantity) || Number(f.unitPrice) !== Number(o.unitPrice) }

/** Lines can be edited on a live schedule that is priced by lines. */
export const canEditLines = (s: Pick<RecurringSchedule, "status" | "variableHours">) => !s.variableHours && (s.status === "ACTIVE" || s.status === "PAUSED")
