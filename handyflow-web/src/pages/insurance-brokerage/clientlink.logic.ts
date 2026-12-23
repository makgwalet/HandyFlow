// A client's private, read-only link: the options staff choose from, and how the client page is worded.
export const LINK_DAYS = [7, 30, 90] as const
export const LINK_NOTE = "The client can only look: their own policies and their own commission invoices. The address is shown once, so copy it now. Anyone who has the address can open the page until it expires or you switch it off."

export interface LinkRow { id: string; label: string | null; state: "ACTIVE" | "EXPIRED" | "REVOKED"; expiresAt: string; lastUsedAt: string | null; useCount: number; createdName: string | null }

export const STATE_LABEL: Record<LinkRow["state"], string> = { ACTIVE: "Active", EXPIRED: "Expired", REVOKED: "Switched off" }

/** The full address to hand over: the web address of this site plus the path the server gave. Never stored. */
export const linkAddress = (origin: string, path: string) => origin.replace(/\/+$/, "") + path

export const linkRequest = (label: string, days: number) => ({ label: label.trim() === "" ? null : label.trim(), days })

/** The first problem with the link form, or "". */
export function linkProblem(label: string, days: number): string {
  if (!(LINK_DAYS as readonly number[]).includes(days)) return "Choose how long the link lasts."
  if (label.trim().length > 100) return "The name is too long (100 characters at most)."
  if (/\d{13}/.test(label.replace(/[\s-]/g, ""))) return "Do not put an identity number in the name."
  return ""
}

export interface PortalPolicy { id: string; policyNumber: string | null; insurer: string | null; lineOfBusiness: string; assetType: string | null; assetReference: string | null; startDate: string | null; expiryDate: string | null; status: string; premiumAmount: number | null; premiumFrequency: string | null; sumInsured: number | null; excessAmount: number | null }
export interface PortalInvoice { id: string; invoiceNumber: string; policyNumber: string | null; invoiceDate: string; dueDate: string; total: number; amountPaid: number; creditedAmount: number; balance: number; status: string }

export const totalOwed = (invoices: PortalInvoice[]) => invoices.reduce((s, i) => s + (i.balance > 0 ? i.balance : 0), 0)
export const owedNote = (invoices: PortalInvoice[]) => totalOwed(invoices) > 0 ? "Open balance" : "Nothing is owing"
