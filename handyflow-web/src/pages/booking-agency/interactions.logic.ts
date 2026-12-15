import type { InteractionChannel, InteractionOutcome, InteractionSummary } from "../../types/bookingAgency.types"

export const CHANNELS: [InteractionChannel, string][] = [["CALL", "Phone call"], ["CHAT", "Web chat"], ["EMAIL", "Email"], ["WHATSAPP", "WhatsApp"], ["SMS", "SMS"], ["OTHER", "Other"]]
export const OUTCOMES: [InteractionOutcome, string][] = [
  ["BOOKED", "Booked"], ["RESCHEDULED", "Rescheduled"], ["CANCELLED", "Cancelled"], ["MESSAGE_TAKEN", "Message taken"],
  ["INFO_GIVEN", "Information given"], ["TRANSFERRED", "Transferred"], ["SPAM", "Spam"], ["OTHER", "Other"],
]
export const MAX_MINUTES = 600
export const MAX_NOTES = 2000
export const MAX_DAYS_BACK = 31

export const channelLabel = (c: string) => CHANNELS.find(([k]) => k === c)?.[1] ?? c
export const outcomeLabel = (o: string) => OUTCOMES.find(([k]) => k === o)?.[1] ?? o

export interface InteractionForm {
  channel: InteractionChannel
  direction: "IN" | "OUT"
  outcome: InteractionOutcome | ""
  callerName: string
  callerPhone: string
  /** yyyy-MM-ddTHH:mm in the person's own clock, as a datetime-local box gives it. */
  startedLocal: string
  minutes: string
  notes: string
}

const pad = (n: number) => String(n).padStart(2, "0")
export const toLocalInput = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`

export const emptyInteractionForm = (now: Date = new Date()): InteractionForm => ({
  channel: "CALL", direction: "IN", outcome: "", callerName: "", callerPhone: "", startedLocal: toLocalInput(now), minutes: "", notes: "",
})

const digits = (s: string) => (s.match(/\d/g) ?? []).length

/** The same checks the server makes, in the same words. Null when it can be logged. */
export function interactionFormError(f: InteractionForm, now: Date = new Date()): string | null {
  if (!f.outcome) return "Choose what came of it."
  const start = new Date(f.startedLocal)
  if (!f.startedLocal || Number.isNaN(start.getTime())) return "Enter when it started."
  if (start.getTime() > now.getTime() + 5 * 60_000) return "The start time is in the future."
  if (start.getTime() < now.getTime() - MAX_DAYS_BACK * 86_400_000) return `Contacts can only be logged up to ${MAX_DAYS_BACK} days late.`
  const phone = f.callerPhone.trim()
  if (phone && phone.length > 50) return "The phone number is too long."
  if (phone && digits(phone) < 7) return "That phone number looks too short."
  if (f.callerName.trim().length > 200) return "The caller's name is too long."
  if (f.minutes.trim() !== "") {
    const m = Number(f.minutes)
    if (!Number.isInteger(m) || m < 0 || m > MAX_MINUTES) return `The length must be a whole number of minutes between 0 and ${MAX_MINUTES}.`
  }
  if (f.notes.trim().length > MAX_NOTES) return `The notes are too long (most ${MAX_NOTES} characters).`
  return null
}

/** The request body: the start time goes as an exact moment (ISO), blanks become null. */
export function interactionRequest(f: InteractionForm) {
  return {
    channel: f.channel,
    direction: f.direction,
    outcome: f.outcome as string,
    callerName: f.callerName.trim() || null,
    callerPhone: f.callerPhone.trim() || null,
    startedAt: new Date(f.startedLocal).toISOString(),
    durationMinutes: f.minutes.trim() === "" ? null : Number(f.minutes),
    notes: f.notes.trim() || null,
  }
}

/** "3 min", "1 h 05 min", or "-" when no length was noted. */
export function durationLabel(seconds: number): string {
  if (!seconds || seconds <= 0) return "-"
  const m = Math.round(seconds / 60)
  if (m < 1) return "under 1 min"
  if (m < 60) return `${m} min`
  return `${Math.floor(m / 60)} h ${pad(m % 60)} min`
}

/** One sentence of what was handled, for the top of the screen and the portal. */
export function summaryLine(s: InteractionSummary): string {
  if (s.total === 0) return "Nothing logged this month."
  const parts = Object.entries(s.byOutcome).sort((a, b) => b[1] - a[1]).map(([k, n]) => `${n} ${outcomeLabel(k).toLowerCase()}`)
  return `${s.total} ${s.total === 1 ? "contact" : "contacts"} handled${s.totalMinutes > 0 ? `, ${s.totalMinutes} minutes in all` : ""}: ${parts.join(", ")}.`
}
