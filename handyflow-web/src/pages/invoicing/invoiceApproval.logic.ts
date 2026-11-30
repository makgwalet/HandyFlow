// src/pages/invoicing/invoiceApproval.logic.ts
//
// Approval before a large invoice is issued: the company's limit, where one invoice stands, and what to tell the person.

export interface ApprovalView { status: "PENDING" | "APPROVED" | "REJECTED"; total: number; requestedBy: string | null; requestedAt: string | null; decidedBy: string | null; decidedAt: string | null; reason: string | null }

/** Anything the server does not clearly say is "no approval asked for". */
export function readApproval(raw: unknown): ApprovalView | null {
  const r = raw as Partial<ApprovalView> | null
  if (!r || (r.status !== "PENDING" && r.status !== "APPROVED" && r.status !== "REJECTED")) return null
  return { status: r.status, total: Number(r.total), requestedBy: r.requestedBy ?? null, requestedAt: r.requestedAt ?? null, decidedBy: r.decidedBy ?? null, decidedAt: r.decidedAt ?? null, reason: r.reason ?? null }
}

export function readLimit(raw: unknown): number | null {
  const v = (raw as { threshold?: unknown } | null)?.threshold
  return v == null || v === "" || !Number.isFinite(Number(v)) ? null : Number(v)
}

/** The message when the limit cannot be saved, or "" (an empty box means no approval). */
export function limitError(text: string): string {
  const t = text.trim()
  if (!t) return ""
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return "Enter an amount in rand with at most two decimals, or leave it empty for no approval."
  const n = Number(t)
  if (n <= 0) return "The amount must be more than 0, or left empty for no approval."
  if (n > 999999999.99) return "That amount is too large."
  return ""
}

export const limitPayload = (text: string): { threshold: number | null } => ({ threshold: text.trim() ? Number(text.trim()) : null })

/** What to show on a draft invoice, or null when approval is not in play. */
export function approvalBanner(a: ApprovalView | null, currentTotal: number): { tone: "info" | "warn" | "bad"; text: string } | null {
  if (!a) return null
  const changed = Math.abs(Number(a.total) - Number(currentTotal)) > 0.004
  if (a.status === "PENDING") return changed
    ? { tone: "warn", text: "This invoice was changed after approval was asked for. Press Issue invoice to ask again." }
    : { tone: "info", text: "Waiting for approval. It will be issued as soon as someone with approval rights approves it." }
  if (a.status === "REJECTED") return { tone: "bad", text: `Not approved${a.reason ? `: ${a.reason}` : ""}. Change the invoice and press Issue invoice to ask again.` }
  return changed ? { tone: "warn", text: "This invoice was changed after it was approved. Press Issue invoice to ask again." } : null
}

export const canDecide = (a: ApprovalView | null, currentTotal: number) => !!a && a.status === "PENDING" && Math.abs(a.total - currentTotal) <= 0.004

export const rejectReasonError = (reason: string) => reason.trim().length < 5 ? "Say why it is not approved (at least 5 characters)." : ""
