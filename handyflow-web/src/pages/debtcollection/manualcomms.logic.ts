// Pure helpers for recording a debtor's reply and a letter staff have posted.
export const REPLY_CHANNELS = [{ value: "SMS", label: "SMS" }, { value: "EMAIL", label: "Email" }, { value: "WHATSAPP", label: "WhatsApp" }, { value: "LETTER", label: "Letter" }]
export const DISPATCH_METHODS = [{ value: "POST", label: "Post" }, { value: "REGISTERED_POST", label: "Registered post" }, { value: "COURIER", label: "Courier" }, { value: "HAND_DELIVERY", label: "Hand delivery" }]
export const LETTER_PURPOSES = [{ value: "DEMAND", label: "Demand" }, { value: "REMINDER", label: "Reminder" }, { value: "DISPUTE_RESPONSE", label: "Dispute response" }, { value: "OTHER", label: "Other" }]

export interface ReplyForm { channel: string; from: string; body: string }
export interface LetterForm { purpose: string; postalAddress: string; subject: string; summary: string; dispatchMethod: string; trackingReference: string }
export const EMPTY_REPLY: ReplyForm = { channel: "SMS", from: "", body: "" }
export const EMPTY_LETTER: LetterForm = { purpose: "DEMAND", postalAddress: "", subject: "", summary: "", dispatchMethod: "REGISTERED_POST", trackingReference: "" }

export function replyProblem(f: ReplyForm): string | null {
  if (!f.from.trim()) return f.channel === "EMAIL" ? "Enter the email address it came from." : "Enter the number or address it came from."
  if (!f.body.trim()) return "Enter what the debtor said."
  return null
}

/** Registered post and courier are normally tracked; a missing reference is a reminder, not an error. */
export function letterProblem(f: LetterForm): string | null {
  if (!f.postalAddress.trim()) return "Enter the address the letter was sent to."
  if (!f.subject.trim()) return "Enter a subject for the letter."
  return null
}
export const trackingHint = (f: LetterForm) => ((f.dispatchMethod === "REGISTERED_POST" || f.dispatchMethod === "COURIER") && !f.trackingReference.trim() ? "Add the tracking reference if you have it; it is useful evidence." : null)

export interface TimelineRow { kind: string; at: string; channel: string | null; direction: string | null; summary: string; status: string | null; refId: string | null }
/** Letters we sent that have no delivery result yet. */
export const lettersAwaitingResult = (rows: TimelineRow[]) => rows.filter(r => r.kind === "COMMUNICATION" && r.channel === "LETTER" && r.direction === "OUTBOUND" && r.status === "SENT" && !!r.refId)
