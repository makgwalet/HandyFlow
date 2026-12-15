import type { BookAgencyBooking, RulebookFaq } from "../../types/bookingAgency.types"
import { MAX_NOTES, type InteractionForm } from "./interactions.logic"

export const MIN_SEARCH = 2
export const SEARCH_DELAY_MS = 250

/** Searching starts at two characters, as on the server. */
export const canSearch = (q: string) => q.trim().length >= MIN_SEARCH

/** A phone link: digits and a leading plus only. Null when there is nothing to dial. */
export function telHref(phone: string | null | undefined): string | null {
  if (!phone) return null
  const cleaned = phone.trim().replace(/[^\d+]/g, "").replace(/(?!^)\+/g, "")
  return cleaned.replace(/\D/g, "").length >= 5 ? `tel:${cleaned}` : null
}

/** Where "book or change a booking" goes: the client's own bookings screen. */
export const workspaceLink = (clientId: string, tab: "diary" | "bookings" = "diary") => `/booking-agency?client=${encodeURIComponent(clientId)}&tab=${tab}`

/** The questions that mention the text, in either the question or the answer. Blank text keeps all of them. */
export function filterFaqs(faqs: RulebookFaq[], text: string): RulebookFaq[] {
  const t = text.trim().toLowerCase()
  if (!t) return faqs
  return faqs.filter(f => f.question.toLowerCase().includes(t) || f.answer.toLowerCase().includes(t))
}

/**
 * What the contact log should say after the agent booked something during the call: the outcome, the caller as the booking has them, and one line of
 * facts. The agent can still change it before saving. Notes are cut to the log's limit.
 */
export function bookedLogDraft(b: Pick<BookAgencyBooking, 'bookingNumber' | 'customerName' | 'customerPhone' | 'offeringName' | 'resourceName' | 'startDatetime'>): Partial<InteractionForm> {
  const when = `${b.startDatetime.slice(0, 10)} ${b.startDatetime.slice(11, 16)}`
  const notes = `Booked ${b.bookingNumber}: ${b.offeringName}, ${when}${b.resourceName ? ` with ${b.resourceName}` : ''}`
  return { outcome: 'BOOKED', callerName: b.customerName ?? '', callerPhone: b.customerPhone ?? '', notes: notes.slice(0, MAX_NOTES) }
}
