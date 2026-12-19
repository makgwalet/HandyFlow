// Wording and checks for products, quote requests, quotes and comparisons. The server decides; this saves a round trip.
// Every figure is what staff typed. The comparison marks the lowest premium among quotes paid at the same frequency, and says plainly that
// a lower premium is not automatically better: cover terms and the client's needs still decide.

export const LINES = [["MOTOR", "Motor"], ["PROPERTY", "Property"], ["HOME", "Home"], ["EQUIPMENT", "Equipment"], ["COMMERCIAL_ASSET", "Commercial asset"], ["LIABILITY", "Liability"], ["OTHER", "Other"]] as const
export const FREQUENCIES = [["MONTHLY", "Monthly"], ["QUARTERLY", "Quarterly"], ["ANNUAL", "Annual"]] as const
export const STEPS = [["REQUESTED", "Requested"], ["SUBMITTED", "Submitted to insurer"], ["RECEIVED", "Quotes received"], ["PRESENTED", "Presented to client"], ["ACCEPTED", "Accepted"], ["DECLINED", "Declined"], ["EXPIRED", "Expired"]] as const
export const STATUS_TONE: Record<string, "neutral" | "info" | "warning" | "success"> = { REQUESTED: "neutral", SUBMITTED: "info", RECEIVED: "info", PRESENTED: "warning", ACCEPTED: "success", DECLINED: "neutral", EXPIRED: "neutral" }
export const AMOUNT_MAX = 1000000000
export const NOT_BETTER_NOTE = "A lower premium is not automatically a better or more suitable product. Compare the cover terms and the client's needs."

export function labelOf(list: readonly (readonly [string, string])[], code: string): string {
  return list.find(([c]) => c === code)?.[1] ?? code
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export function productProblem(name: string, line: string, notes: string): string | null {
  const n = name.trim()
  if (n.length < 2) return "Enter the product name"
  if (n.length > 100) return "The product name is too long"
  if (!line) return "Choose a type of cover"
  if (notes.trim().length > 500) return "The note is too long"
  if (looksLikeIdNumber(n) || looksLikeIdNumber(notes)) return "Do not put identity numbers on a product"
  return null
}

export interface RequestForm { clientId: string; lineOfBusiness: string; description: string }

export function requestProblem(f: RequestForm): string | null {
  if (!f.clientId) return "Choose the client"
  if (!f.lineOfBusiness) return "Choose a type of cover"
  const d = f.description.trim()
  if (d.length < 3) return "Say what is to be insured in a few words"
  if (d.length > 300) return "The description is too long"
  if (looksLikeIdNumber(d)) return "Do not put identity numbers in a quote request"
  return null
}

export interface QuoteForm {
  insurerId: string; productId: string; premium: string; frequency: string; excess: string; sumInsured: string; receivedOn: string; validUntil: string
  limits: string; exclusions: string; conditions: string; benefits: string; adviserNote: string
}

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function quoteProblem(f: QuoteForm, today: string, isNew: boolean): string | null {
  if (isNew && !f.insurerId) return "Choose the insurer"
  const p = Number(f.premium)
  if (f.premium.trim() === "" || !Number.isFinite(p) || p <= 0) return "Enter the premium"
  if (p > AMOUNT_MAX) return "The premium is too large"
  if (!f.frequency) return "Choose a premium frequency"
  if (f.excess.trim() !== "") { const e = Number(f.excess); if (!Number.isFinite(e) || e < 0 || e > AMOUNT_MAX) return "The excess must be 0 or more" }
  if (f.sumInsured.trim() !== "") { const s = Number(f.sumInsured); if (!Number.isFinite(s) || s <= 0 || s > AMOUNT_MAX) return "The sum insured must be above 0" }
  if (!f.receivedOn) return "Enter the date the quote was received"
  if (f.receivedOn > today) return "The date received cannot be in the future"
  if (f.validUntil && f.validUntil < f.receivedOn) return "The quote cannot be valid until before it was received"
  if (f.limits.trim().length > 500 || f.adviserNote.trim().length > 500) return "A note is too long"
  if (f.exclusions.trim().length > 1000 || f.conditions.trim().length > 1000 || f.benefits.trim().length > 1000) return "A note is too long"
  if ([f.limits, f.exclusions, f.conditions, f.benefits, f.adviserNote].some(looksLikeIdNumber)) return "Do not put identity numbers in a quote"
  return null
}

export function quoteBody(f: QuoteForm) {
  const num = (s: string) => (s.trim() === "" ? null : Number(s))
  const txt = (s: string) => s.trim() || null
  return {
    insurerId: f.insurerId, productId: f.productId || null, premium: Number(f.premium), frequency: f.frequency, excess: num(f.excess), sumInsured: num(f.sumInsured),
    receivedOn: f.receivedOn, validUntil: f.validUntil || null, limits: txt(f.limits), exclusions: txt(f.exclusions), conditions: txt(f.conditions), benefits: txt(f.benefits), adviserNote: txt(f.adviserNote),
  }
}

/** Quotes can be added or edited only while the request is submitted or received. */
export function quotesEditable(status: string): boolean {
  return status === "SUBMITTED" || status === "RECEIVED"
}

export type Needs = "quote" | "note" | null

/** What staff can do next with a request. Nothing once accepted, declined or expired. */
export function nextMoves(status: string): { to: string; label: string; needs: Needs }[] {
  const out: { to: string; label: string; needs: Needs }[] = []
  if (status === "REQUESTED") out.push({ to: "SUBMITTED", label: "Mark submitted", needs: null })
  if (status === "SUBMITTED") out.push({ to: "RECEIVED", label: "Quotes received", needs: null })
  if (status === "RECEIVED") out.push({ to: "PRESENTED", label: "Present to client", needs: null })
  if (status === "PRESENTED") out.push({ to: "ACCEPTED", label: "Client accepted", needs: "quote" })
  if (["REQUESTED", "SUBMITTED", "RECEIVED", "PRESENTED"].includes(status)) {
    out.push({ to: "DECLINED", label: "Client declined", needs: "note" }, { to: "EXPIRED", label: "Mark expired", needs: null })
  }
  return out
}

export function declineProblem(note: string): string | null {
  const n = note.trim()
  if (n.length < 3) return "Say why in a few words"
  if (n.length > 500) return "The note is too long"
  if (looksLikeIdNumber(n)) return "Do not put identity numbers in a note"
  return null
}

export function moveBody(to: string, quoteId: string, note: string) {
  return { status: to, quoteId: to === "ACCEPTED" ? quoteId : null, note: to === "DECLINED" ? note.trim() : null }
}

export interface Priced { id?: string; key?: string; premium: number; frequency: string }

/**
 * The quotes with the lowest premium within each payment frequency, only where at least two quotes are paid at that frequency, since a
 * monthly figure and an annual one cannot be compared as they stand. Ties are all marked. This marks a number, never a recommendation.
 */
export function lowestPremiumKeys(quotes: Priced[]): Set<string> {
  const out = new Set<string>()
  for (const [freq] of FREQUENCIES) {
    const group = quotes.filter(q => q.frequency === freq)
    if (group.length < 2) continue
    const min = Math.min(...group.map(q => Number(q.premium)))
    for (const q of group) if (Number(q.premium) === min) out.add((q.id ?? q.key) as string)
  }
  return out
}

/** "Valid until 2027-01-01", "Expired 2026-12-01", or "No validity date". */
export function validityText(validUntil: string | null, today: string): string {
  if (!validUntil) return "No validity date"
  return validUntil < today ? `Expired ${validUntil}` : `Valid until ${validUntil}`
}

export function expired(validUntil: string | null, today: string): boolean {
  return !!validUntil && validUntil < today
}

export function requestsLine(rows: { status: string }[]): string {
  if (rows.length === 0) return "No quote requests to show."
  const open = rows.filter(r => ["REQUESTED", "SUBMITTED", "RECEIVED", "PRESENTED"].includes(r.status)).length
  return open === 0 ? "Every quote request here has an outcome." : `${open} quote request${open === 1 ? " is" : "s are"} still open.`
}
