// src/pages/booking-agency/reminders.logic.ts
//
// The small decisions behind the reminder log screen, kept out of the screen so they can be tested.
import type { ReminderSent, ReminderUpcoming } from "../../types/bookingAgency.types"

export const DAY_CHOICES = [7, 14, 30] as const

export function kindLabel(kind: ReminderSent["kind"]): string {
  return kind === "BOOKING" ? "Customer reminder" : kind === "APPROVAL" ? "Approval reminder" : "Payment reminder"
}

export function stateLabel(state: ReminderUpcoming["state"]): string {
  switch (state) {
    case "SENT": return "Sent"
    case "DUE_NOW": return "Going out soon"
    case "WAITING": return "Will be sent"
    case "OFF": return "Reminders off"
    case "NO_EMAIL": return "No email"
    case "TOO_CLOSE": return "Too close"
    default: return state
  }
}

export function stateTone(state: ReminderUpcoming["state"]): "success" | "info" | "warning" | "neutral" {
  if (state === "SENT") return "success"
  if (state === "DUE_NOW" || state === "WAITING") return "info"
  if (state === "OFF") return "neutral"
  return "warning"
}

/** Bookings that will NOT get a reminder and where staff can do something about it (not "already sent"). */
export function problems(rows: ReminderUpcoming[]): ReminderUpcoming[] {
  return rows.filter(r => !r.willSend && r.state !== "SENT")
}

export interface Counts { sent: number; willSend: number; noEmail: number; off: number; tooClose: number }

export function counts(rows: ReminderUpcoming[]): Counts {
  const c: Counts = { sent: 0, willSend: 0, noEmail: 0, off: 0, tooClose: 0 }
  for (const r of rows) {
    if (r.state === "SENT") c.sent++
    else if (r.willSend) c.willSend++
    else if (r.state === "NO_EMAIL") c.noEmail++
    else if (r.state === "OFF") c.off++
    else c.tooClose++
  }
  return c
}

/** One sentence at the top: what staff need to know first. */
export function headline(rows: ReminderUpcoming[]): string {
  if (rows.length === 0) return "No confirmed bookings in the next two days."
  const c = counts(rows)
  const missing = c.noEmail + c.off + c.tooClose
  if (missing === 0) return `All ${rows.length} booking${rows.length === 1 ? "" : "s"} in the next two days ${rows.length === 1 ? "has" : "have"} a reminder sent or on the way.`
  const parts: string[] = []
  if (c.noEmail) parts.push(`${c.noEmail} with no customer email`)
  if (c.off) parts.push(`${c.off} for clients with reminders switched off`)
  if (c.tooClose) parts.push(`${c.tooClose} too close to the start`)
  return `${missing} booking${missing === 1 ? "" : "s"} in the next two days will not get a reminder: ${parts.join(", ")}.`
}

/** Sent entries for one kind. */
export function ofKind(rows: ReminderSent[], kind: ReminderSent["kind"] | "ALL"): ReminderSent[] {
  return kind === "ALL" ? rows : rows.filter(r => r.kind === kind)
}
