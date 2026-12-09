// Pure helpers for the do-not-contact register.
export interface OptOut { id: string; contactValue: string; channel: string | null; reason: string; source: string; recordedByUserName: string | null; createdAt: string; revokedAt: string | null; revokeReason: string | null }

export const CHANNELS: { value: string; label: string }[] = [
  { value: "", label: "All channels" }, { value: "SMS", label: "SMS" }, { value: "EMAIL", label: "Email" }, { value: "LETTER", label: "Letter" }, { value: "WHATSAPP", label: "WhatsApp" },
]
export const channelLabel = (c: string | null) => CHANNELS.find(x => x.value === (c ?? ""))?.label ?? c ?? "All channels"
export const MIN_REASON = 5

/** Null when the entry can be saved. An email needs an @ and a dot; otherwise at least 7 digits. */
export function entryProblem(contact: string, reason: string): string | null {
  const c = contact.trim()
  if (!c) return "Enter the email address or phone number."
  const isEmail = c.includes("@")
  if (isEmail ? !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(c) : c.replace(/\D/g, "").length < 7) return isEmail ? "That does not look like an email address." : "That does not look like a phone number."
  if (reason.trim().length < MIN_REASON) return `Give a reason of at least ${MIN_REASON} characters.`
  return null
}

export const revokeProblem = (reason: string) => (reason.trim().length < MIN_REASON ? `Give a reason for lifting this (at least ${MIN_REASON} characters).` : null)

/** Case-insensitive filter on the contact or the reason. */
export function filterOptOuts(list: OptOut[], text: string): OptOut[] {
  const t = text.trim().toLowerCase()
  return t ? list.filter(o => o.contactValue.toLowerCase().includes(t) || (o.reason ?? "").toLowerCase().includes(t)) : list
}
