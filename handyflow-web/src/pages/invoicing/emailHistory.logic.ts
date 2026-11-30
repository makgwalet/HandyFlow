// src/pages/invoicing/emailHistory.logic.ts
//
// How the emails sent about a document are described: what each one was, how it went, and whether a person can try it again.
import type { ChipTone } from "../../components/ui/Chip"

export interface EmailItem {
  id: string
  kind: string
  to: string
  subject: string
  status: "PENDING" | "SENT" | "FAILED" | "ERROR" | string
  attempts: number
  lastError: string | null
  createdAt: string
  sentAt: string | null
  /** Set when the address reported the email as undeliverable after it was sent. */
  bouncedAt?: string | null
  bounceReason?: string | null
}

const KIND: Record<string, string> = {
  INVOICE: "Invoice", RECEIPT: "Payment receipt", REMINDER: "Overdue reminder", RECURRING: "Recurring invoice",
  QUOTE: "Quote", QUOTE_EXPIRING: "Quote expiry notice", CREDIT_NOTE: "Credit note", STATEMENT: "Statement",
}
export const kindLabel = (k: string) => KIND[k] ?? "Email"

/** One line for the status chip. */
export function statusLabel(e: Pick<EmailItem, "status" | "attempts"> & { bouncedAt?: string | null }): string {
  if (e.bouncedAt) return "Bounced"
  switch (e.status) {
    case "SENT": return "Sent"
    case "PENDING": return e.attempts > 0 ? `Retrying (try ${e.attempts} failed)` : "Queued"
    case "FAILED": return "Not delivered"
    case "ERROR": return "Not sent"
    default: return e.status
  }
}

/** The chip colour for an email, a bounce counting as a failure. */
export const itemTone = (e: Pick<EmailItem, "status"> & { bouncedAt?: string | null }): ChipTone => (e.bouncedAt ? "bad" : statusTone(e.status))

export function statusTone(status: string): ChipTone {
  return status === "SENT" ? "ok" : status === "PENDING" ? "info" : status === "FAILED" || status === "ERROR" ? "bad" : "neutral"
}

/** Only an email we gave up on can be tried again (one sent from a screen was reported to the person at the time). */
export const canRetry = (e: Pick<EmailItem, "status">, mayRetry: boolean) => mayRetry && e.status === "FAILED"

/** The line under the subject: where it went, and why it failed if it did. */
export function detailLine(e: Pick<EmailItem, "to" | "status" | "lastError"> & { bouncedAt?: string | null; bounceReason?: string | null }): string {
  const base = e.to ? `To ${e.to}` : "No address"
  if (e.bouncedAt) return e.bounceReason ? `${base} · ${e.bounceReason}` : `${base} · the address could not receive it`
  return (e.status === "FAILED" || e.status === "ERROR" || e.status === "PENDING") && e.lastError ? `${base} · ${e.lastError}` : base
}

/** How many emails need attention, for a badge. */
export const problemCount = (items: (Pick<EmailItem, "status"> & { bouncedAt?: string | null })[]) => items.filter(i => i.status === "FAILED" || !!i.bouncedAt).length

/** A sent email whose address turned out to be dead can be reported, which stops automatic mail to that address. */
export const canReportBounce = (e: Pick<EmailItem, "status"> & { bouncedAt?: string | null }, may: boolean) => may && e.status === "SENT" && !e.bouncedAt

/** After the address is fixed, or a report was a mistake, automatic mail to it can start again. */
export const canAllowAgain = (e: { bouncedAt?: string | null }, may: boolean) => may && !!e.bouncedAt
