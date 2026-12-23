// A client's private, read-only link: the options staff choose from, and how the client page is worded.
export const LINK_DAYS = [7, 30, 90] as const
export const LINK_NOTE = "The client can only look: their own policies, their own commission invoices and any files you share (and fees, if you choose). The address is shown once, so copy it now. Anyone who has the address can open the page until it expires or you switch it off."

export interface LinkRow { id: string; label: string | null; showFees: boolean; state: "ACTIVE" | "EXPIRED" | "REVOKED"; expiresAt: string; lastUsedAt: string | null; useCount: number; createdName: string | null }

export const STATE_LABEL: Record<LinkRow["state"], string> = { ACTIVE: "Active", EXPIRED: "Expired", REVOKED: "Switched off" }

/** The full address to hand over: the web address of this site plus the path the server gave. Never stored. */
export const linkAddress = (origin: string, path: string) => origin.replace(/\/+$/, "") + path

export const linkRequest = (label: string, days: number, showFees = false) => ({ label: label.trim() === "" ? null : label.trim(), days, showFees })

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

// ── policy documents ──
export const DOC_TYPES = ["SCHEDULE", "CERTIFICATE", "INVOICE", "ENDORSEMENT", "VALUATION", "OTHER"] as const
export const MAX_FILE_MB = 15
export const SHARE_NOTE = "A file is private until you share it. Shared files can be downloaded by the client from their link, so check the file first. Do not share anything that is not theirs."

export interface PolicyDoc { id: string; docType: string; fileName: string; sizeBytes: number; sharedWithClient: boolean; uploadedName: string | null }
export interface PortalDoc { id: string; policyId: string; docType: string; fileName: string; sizeBytes: number }

export const docTypeLabel = (t: string) => t.replaceAll("_", " ").toLowerCase()
export const fileSize = (b: number) => (b >= 1024 * 1024 ? `${(b / (1024 * 1024)).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1024))} KB`)
/** The first problem with a file chosen to upload, or "". */
export function fileProblem(name: string, size: number): string {
  if (size <= 0) return "Choose a file to upload."
  if (size > MAX_FILE_MB * 1024 * 1024) return `The file is larger than ${MAX_FILE_MB} MB.`
  if (/\d{13}/.test(name.replace(/[\s-]/g, ""))) return "Rename the file first: its name must not contain an identity number."
  return ""
}
export const shareLabel = (d: PolicyDoc) => (d.sharedWithClient ? "Shared with client" : "Private")

export interface PortalFee { id: string; feeType: string; amount: number; chargedOn: string; reference: string | null; status: string; paidOn: string | null }
export const FEE_STATUS_LABEL: Record<string, string> = { CHARGED: "Charged", PAID: "Paid", WAIVED: "Waived" }
export const SHOW_FEES_NOTE = "Also show the client the fees you have recorded for them (type, amount, date, reference and whether paid or waived). Your notes and waive reasons are never shown."
export const feeStatus = (s: string) => FEE_STATUS_LABEL[s] ?? s.toLowerCase()
export const feesOutstanding = (fees: PortalFee[]) => fees.filter(f => f.status === "CHARGED").reduce((a, f) => a + f.amount, 0)
