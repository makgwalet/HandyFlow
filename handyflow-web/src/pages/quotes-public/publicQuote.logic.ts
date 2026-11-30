// The public quote page: what the client sees at /q/:token, and the checks before they accept or decline.
// Pure functions, no React, so the rules are tested on their own.

export interface PublicQuoteLine {
  description: string; unit?: string | null; quantity: number; unitPrice: number; vatRate?: number | null; lineTotal: number
}

export interface PublicQuote {
  quoteNumber: string; status: string; companyName: string; title?: string | null
  subtotal: number; vatTotal: number; total: number; currency?: string
  expiresAt: string | null; lineItems: PublicQuoteLine[]; actionable: boolean
  clientName?: string | null; notes?: string | null; contactEmail?: string | null; contactPhone?: string | null
  acceptedByName?: string | null; acceptedAt?: string | null; rejectedAt?: string | null; rejectionReason?: string | null
}

export type QuoteState = "open" | "accepted" | "declined" | "expired" | "closed"

export const MAX_NAME = 200
export const MAX_REASON = 500

/** Where the quote stands, for the banner and for which actions to offer. */
export function quoteState(q: Pick<PublicQuote, "status" | "actionable">): QuoteState {
  if (q.actionable) return "open"
  switch (q.status) {
    case "ACCEPTED": case "INVOICED": return "accepted"
    case "REJECTED": return "declined"
    case "EXPIRED": return "expired"
    case "SENT": return "expired"   // sent but no longer actionable: its validity date has passed
    default: return "closed"
  }
}

export const cleanName = (s: string) => s.replace(/\s+/g, " ").trim()

/** Why the name can't be used to accept yet, or null when it can. */
export function nameError(raw: string): string | null {
  const n = cleanName(raw)
  if (n.length < 2) return "Type your full name to accept this quote."
  if (n.length > MAX_NAME) return "That name is too long."
  return null
}

export function reasonError(raw: string): string | null {
  return raw.trim().length > MAX_REASON ? `Keep the reason to ${MAX_REASON} characters or fewer.` : null
}

/** VAT is only shown when the quote carries some. */
export const showsVat = (q: Pick<PublicQuote, "vatTotal">) => (q.vatTotal ?? 0) > 0

export function bannerText(q: PublicQuote): { tone: "ok" | "warn" | "bad" | "info"; text: string } | null {
  switch (quoteState(q)) {
    case "accepted":
      return { tone: "ok", text: q.acceptedByName ? `Accepted by ${q.acceptedByName}. ${q.companyName} has been told.` : `This quote has been accepted. ${q.companyName} has been told.` }
    case "declined":
      return { tone: "info", text: `This quote was declined.${q.rejectionReason ? ` Reason given: ${q.rejectionReason}` : ""}` }
    case "expired":
      return { tone: "warn", text: `This quote is no longer valid. Please contact ${q.companyName} for an updated quote.` }
    case "closed":
      return { tone: "warn", text: "This quote can't be answered online." }
    default:
      return null
  }
}

/** A message for a failed request that the client can act on. */
export function failureMessage(err: unknown): string {
  const e = err as { response?: { status?: number; data?: { message?: string } } }
  const status = e?.response?.status
  if (status === 404) return "This link isn't valid. Check the email you received, or contact the business that sent it."
  const msg = e?.response?.data?.message
  if (msg) return msg
  return "Something went wrong. Please try again in a moment."
}
