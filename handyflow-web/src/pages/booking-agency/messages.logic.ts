import type { AgencyMessage } from "../../types/bookingAgency.types"

export const MAX_BODY = 4000

export interface MessageForm {
  callerName: string
  callerPhone: string
  callerEmail: string
  body: string
  urgent: boolean
}

export const emptyMessageForm = (): MessageForm => ({ callerName: "", callerPhone: "", callerEmail: "", body: "", urgent: false })

const digits = (s: string) => (s.match(/\d/g) ?? []).length

/** The same checks the server makes, in the same words, so the person sees the problem before pressing Save. Null when it can be saved. */
export function messageFormError(f: MessageForm): string | null {
  if (!f.callerName.trim()) return "Enter the caller's name."
  if (f.callerName.trim().length > 200) return "The caller's name is too long."
  const phone = f.callerPhone.trim()
  const email = f.callerEmail.trim()
  if (!phone && !email) return "Enter a phone number or an email address so the client can reply."
  if (phone && phone.length > 50) return "The phone number is too long."
  if (phone && digits(phone) < 7) return "That phone number looks too short."
  if (email && (email.length > 255 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))) return "That email address does not look right."
  if (!f.body.trim()) return "Write the message."
  if (f.body.trim().length > MAX_BODY) return `The message is too long (most ${MAX_BODY} characters).`
  return null
}

/** The request body the server takes: blank phone or email become null. */
export function messageRequest(f: MessageForm) {
  return {
    callerName: f.callerName.trim(),
    callerPhone: f.callerPhone.trim() || null,
    callerEmail: f.callerEmail.trim() || null,
    body: f.body.trim(),
    urgency: f.urgent ? ("URGENT" as const) : ("NORMAL" as const),
  }
}

export function canCloseMessage(m: Pick<AgencyMessage, "status">): boolean { return m.status === "NEW" || m.status === "READ" }

/** What the staff see about where the message has got to. */
export function deliveryLine(m: Pick<AgencyMessage, "status" | "emailedAt" | "readAt" | "readBy" | "closedByName">, fmt: (iso: string) => string): string {
  if (m.status === "CLOSED") return m.closedByName ? `Closed by ${m.closedByName}` : "Closed"
  if (m.status === "READ") return `Read${m.readBy ? ` by ${m.readBy}` : ""}${m.readAt ? ` on ${fmt(m.readAt)}` : ""}`
  if (!m.emailedAt) return "Not emailed: the client has no contact email. Add one, or phone them."
  return `Emailed ${fmt(m.emailedAt)}, not read yet`
}

/** Messages still waiting for the client to read, for badges. */
export function unreadOf<T extends { status: string }>(rows: T[]): number { return rows.filter(r => r.status === "NEW").length }
