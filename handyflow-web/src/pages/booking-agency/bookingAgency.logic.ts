// Pure helpers for the booking agency page: dates in the person's own calendar (never through UTC) and the client form.

/** yyyy-mm-dd of a date in the local calendar. toISOString() would go through UTC and show the day before in South Africa. */
export function localDate(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${m}-${day}`
}

export function addDays(d: Date, days: number): Date {
  const out = new Date(d.getFullYear(), d.getMonth(), d.getDate())
  out.setDate(out.getDate() + days)
  return out
}

export interface InvoicePeriod { periodStart: string; periodEnd: string; invoiceDate: string; dueDate: string; label: string }

/** The retainer invoice for the month that `now` falls in: first to last day of that month, issued today, due `termDays` later. */
export function monthPeriod(now: Date, termDays = 30): InvoicePeriod {
  const start = new Date(now.getFullYear(), now.getMonth(), 1)
  const end = new Date(now.getFullYear(), now.getMonth() + 1, 0)
  const label = start.toLocaleDateString('en-ZA', { month: 'long', year: 'numeric' })
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  return { periodStart: localDate(start), periodEnd: localDate(end), invoiceDate: localDate(today), dueDate: localDate(addDays(today, termDays)), label }
}

export interface ClientForm {
  tradingName: string; businessType: string; contactName: string; contactEmail: string; contactPhone: string; notes: string; retainer: string
  /** Bookings the retainer covers each month, and the fee for each booking above that. Both optional; blank is left unchanged. */
  included?: string; extraFee?: string
  /** Contact billing: contacts included, fee per extra contact, fee per minute handled. */
  includedContacts?: string; contactFee?: string; minuteFee?: string
  /** The number customers dial for this client. Empty clears it. */
  answeringNumber?: string
  /** Send this client's customers booking reminders. Missing means yes. */
  reminders?: boolean
  /** Customers can move or cancel their own booking from the link in their email. Missing means yes. */
  selfService?: boolean
  /** Bookings made for this client wait for the client's approval. Missing means no. */
  approval?: boolean
}

/** Returns an error message, or null when the form can be saved. */
export function clientFormError(f: ClientForm): string | null {
  if (!f.tradingName.trim()) return 'Trading name is required'
  if (f.contactEmail.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.contactEmail.trim())) return 'Contact email does not look right'
  if (f.approval && !f.contactEmail.trim()) return 'Add the contact email first: approval requests are sent there'
  if (f.retainer.trim()) {
    const n = Number(f.retainer.replace(/\s/g, '').replace(',', '.'))
    if (!Number.isFinite(n) || n < 0) return 'Monthly retainer must be zero or more'
  }
  if (f.included?.trim()) {
    const n = Number(f.included.trim())
    if (!Number.isInteger(n) || n < 0) return 'Included bookings must be a whole number, zero or more'
  }
  if (f.extraFee?.trim()) {
    const n = Number(f.extraFee.replace(/\s/g, '').replace(',', '.'))
    if (!Number.isFinite(n) || n < 0) return 'The fee per extra booking must be zero or more'
  }
  if (f.includedContacts?.trim()) {
    const n = Number(f.includedContacts.trim())
    if (!Number.isInteger(n) || n < 0) return 'Included contacts must be a whole number, zero or more'
  }
  if (f.contactFee?.trim()) {
    const n = Number(f.contactFee.replace(/\s/g, '').replace(',', '.'))
    if (!Number.isFinite(n) || n < 0) return 'The fee per extra contact must be zero or more'
  }
  if (f.minuteFee?.trim()) {
    const n = Number(f.minuteFee.replace(/\s/g, '').replace(',', '.'))
    if (!Number.isFinite(n) || n < 0) return 'The fee per minute must be zero or more'
  }
  return null
}

/** What is sent to the server. Empty text is sent as empty (so it clears the field); the retainer is left out when blank so it is not changed. */
export function clientPayload(f: ClientForm): Record<string, unknown> {
  const body: Record<string, unknown> = {
    tradingName: f.tradingName.trim(), businessType: f.businessType.trim(), contactName: f.contactName.trim(),
    contactEmail: f.contactEmail.trim(), contactPhone: f.contactPhone.trim(), notes: f.notes.trim(),
  }
  if (f.retainer.trim()) body.monthlyRetainerAmount = Number(f.retainer.replace(/\s/g, '').replace(',', '.'))
  if (f.reminders !== undefined) body.customerReminders = f.reminders
  if (f.selfService !== undefined) body.customerSelfService = f.selfService
  if (f.approval !== undefined) body.requiresApproval = f.approval
  if (f.included?.trim()) body.includedBookings = Number(f.included.trim())
  if (f.extraFee?.trim()) body.extraBookingFee = Number(f.extraFee.replace(/\s/g, '').replace(',', '.'))
  if (f.answeringNumber !== undefined) body.answeringNumber = f.answeringNumber.trim()
  if (f.includedContacts?.trim()) body.includedInteractions = Number(f.includedContacts.trim())
  if (f.contactFee?.trim()) body.interactionFee = Number(f.contactFee.replace(/\s/g, '').replace(',', '.'))
  if (f.minuteFee?.trim()) body.minuteFee = Number(f.minuteFee.replace(/\s/g, '').replace(',', '.'))
  return body
}

/** True when the client has anything to bill: a retainer, or a fee for each booking. */
export function hasBillingTerms(c: { monthlyRetainerAmount: number | null; extraBookingFee?: number | null; interactionFee?: number | null; minuteFee?: number | null }): boolean {
  return (c.monthlyRetainerAmount ?? 0) > 0 || (c.extraBookingFee ?? 0) > 0 || (c.interactionFee ?? 0) > 0 || (c.minuteFee ?? 0) > 0
}

/** One plain sentence on how this client is billed, or null when nothing is set. Amounts are formatted by the caller. */
export function billingSummary(c: { monthlyRetainerAmount: number | null; includedBookings?: number | null; extraBookingFee?: number | null; includedInteractions?: number | null; interactionFee?: number | null; minuteFee?: number | null }, money: (n: number) => string): string | null {
  const parts: string[] = []
  const retainer = (c.monthlyRetainerAmount ?? 0) > 0
  const perBooking = (c.extraBookingFee ?? 0) > 0
  if (retainer) parts.push(`Monthly retainer ${money(c.monthlyRetainerAmount ?? 0)}`)
  if (perBooking) {
    const inc = c.includedBookings ?? 0
    parts.push(inc > 0 ? `${inc} booking${inc === 1 ? '' : 's'} included, then ${money(c.extraBookingFee ?? 0)} each` : `${money(c.extraBookingFee ?? 0)} per booking`)
  }
  if ((c.interactionFee ?? 0) > 0) {
    const inc = c.includedInteractions ?? 0
    parts.push(inc > 0 ? `${inc} contact${inc === 1 ? '' : 's'} included, then ${money(c.interactionFee ?? 0)} each` : `${money(c.interactionFee ?? 0)} per contact handled`)
  }
  if ((c.minuteFee ?? 0) > 0) parts.push(`${money(c.minuteFee ?? 0)} per minute handled`)
  return parts.length ? parts.join('. ') + ', excluding VAT.' : null
}

export interface ExtraLineRow { description: string; quantity: string; unitPrice: string }

/** Reads the extra-line rows the person typed. Fully blank rows are ignored. Returns the lines, or the first problem. */
export function parseExtraLines(rows: ExtraLineRow[]): { lines: { description: string; quantity: number; unitPrice: number }[]; error: string | null } {
  const lines: { description: string; quantity: number; unitPrice: number }[] = []
  for (const r of rows) {
    if (!r.description.trim() && !r.quantity.trim() && !r.unitPrice.trim()) continue
    if (!r.description.trim()) return { lines: [], error: 'Every extra line needs a description' }
    const q = Number(r.quantity.replace(/\s/g, '').replace(',', '.'))
    const p = Number(r.unitPrice.replace(/\s/g, '').replace(',', '.'))
    if (!r.quantity.trim() || !Number.isFinite(q) || q <= 0) return { lines: [], error: `"${r.description.trim()}": quantity must be more than zero` }
    if (!r.unitPrice.trim() || !Number.isFinite(p)) return { lines: [], error: `"${r.description.trim()}": enter a price (a minus sign makes it a discount)` }
    lines.push({ description: r.description.trim(), quantity: q, unitPrice: p })
  }
  if (lines.length > 20) return { lines: [], error: 'An invoice can have at most 20 extra lines' }
  return { lines, error: null }
}

/** Money typed by a person: spaces and a decimal comma are allowed. NaN when it is not a number. */
export function parseMoney(text: string): number {
  const t = text.replace(/\s/g, '').replace(',', '.')
  return t === '' ? NaN : Number(t)
}

/** True when a credit note can be made on this invoice: it has been sent and some of it has not been credited yet (even if it is paid). */
export function canCredit(inv: { status: string; balance: number; creditable?: number }): boolean {
  return ['SENT', 'PARTIAL', 'OVERDUE', 'PAID'].includes(inv.status) && (inv.creditable ?? inv.balance) > 0
}

/** True when a client's credit on account can be used against this invoice. */
export function canUseCredit(inv: { status: string; balance: number }, available: number): boolean {
  return ['SENT', 'PARTIAL', 'OVERDUE'].includes(inv.status) && inv.balance > 0 && available > 0
}

/** The most credit that can be used on an invoice: what it owes, or what the account holds if that is less. */
export function mostCreditUsable(balance: number, available: number): number {
  return Math.max(0, Math.round(Math.min(balance, available) * 100) / 100)
}

/** What happens to the money when a paid invoice is credited, in words (empty when nothing has been paid beyond what is owed). */
export function creditOnAccountNote(creditAmount: number, balance: number): string {
  const extra = Math.round((creditAmount - Math.max(0, balance)) * 100) / 100
  return extra > 0 ? `R ${extra.toFixed(2)} of this was already paid, so it will become credit on the client's account to use on a later invoice. No money is paid back.` : ''
}

/** An error message for the credit form, or null when it can be sent. Mirrors the server's rules so the button can say why it is off. */
export function creditFormError(amountText: string, reason: string, creditable: number): string | null {
  const n = parseMoney(amountText)
  if (!Number.isFinite(n) || n <= 0) return 'Enter an amount above zero'
  if (Math.round(n * 100) / 100 !== n) return 'Use at most two decimals'
  if (n > creditable + 0.0001) return `A credit cannot be more than what has not been credited yet, R ${creditable.toFixed(2)}`
  if (reason.trim().length < 3) return 'Say why you are crediting this invoice'
  if (reason.trim().length > 500) return 'The reason can be at most 500 characters'
  return null
}

/** An invoice can be voided when no money has come in and no credit has been made against it. */
export function canVoid(inv: { status: string; amountPaid: number; amountCredited?: number }): boolean {
  return inv.status !== 'VOID' && inv.status !== 'CREDITED' && inv.amountPaid === 0 && !(inv.amountCredited && inv.amountCredited > 0)
}
