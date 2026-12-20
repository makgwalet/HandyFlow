// SC-4: which lifecycle buttons a supplier gets in each status, and wording for compliance. Pure.

export interface LifecycleAction { path: string; label: string; needsReason: boolean; danger?: boolean }

const A = {
  approve:    { path: "approve", label: "Approve", needsReason: false },
  reject:     { path: "reject", label: "Reject", needsReason: true, danger: true },
  suspend:    { path: "suspend", label: "Suspend", needsReason: true },
  block:      { path: "block", label: "Block", needsReason: true, danger: true },
  reinstate:  { path: "reinstate", label: "Reinstate", needsReason: true },
  deactivate: { path: "deactivate", label: "Deactivate", needsReason: true, danger: true },
  reopen:     { path: "reopen", label: "Reopen", needsReason: true },
} satisfies Record<string, LifecycleAction>

/** Mirrors the server's allowed moves (SupplierStatus.allowedNext). The server still decides. */
export function actionsFor(status: string): LifecycleAction[] {
  switch (status) {
    case "PENDING_APPROVAL": return [A.approve, A.reject]
    case "ACTIVE": return [A.suspend, A.block, A.deactivate]
    case "SUSPENDED": return [A.reinstate, A.block, A.deactivate]
    case "BLACKLISTED": return [A.reinstate, A.deactivate]
    case "INACTIVE": return [A.reopen]
    default: return []
  }
}

const DOC_LABELS: Record<string, string> = {
  TAX_CLEARANCE: "Tax clearance", VAT_REGISTRATION: "VAT registration", COID_GOOD_STANDING: "COID good standing",
  BBBEE_CERTIFICATE: "B-BBEE certificate", COMPANY_REGISTRATION: "Company registration", BANK_CONFIRMATION: "Bank confirmation letter",
  INSURANCE_CERTIFICATE: "Insurance certificate", PROFESSIONAL_REGISTRATION: "Professional registration", ISO_CERTIFICATE: "ISO certificate", OTHER: "Other",
}
export const DOC_TYPES = Object.keys(DOC_LABELS)
export const docLabel = (t: string) => DOC_LABELS[t] ?? t
/** These must carry an expiry date (mirrors SupplierDocType). */
export const expiryRequired = (t: string) => ["TAX_CLEARANCE", "COID_GOOD_STANDING", "BBBEE_CERTIFICATE", "INSURANCE_CERTIFICATE", "PROFESSIONAL_REGISTRATION", "ISO_CERTIFICATE"].includes(t)

export function docProblem(docType: string, expiryDate: string, issuedDate: string): string | null {
  if (!docType) return "Choose the document type"
  if (expiryRequired(docType) && !expiryDate) return `${docLabel(docType)} needs an expiry date`
  if (expiryDate && issuedDate && expiryDate < issuedDate) return "The expiry date is before the issue date"
  return null
}

export const overallLabel = (o: string) => ({ COMPLIANT: "Compliant", EXPIRING: "Expiring soon", NON_COMPLIANT: "Not compliant", NOT_REQUIRED: "No documents required" } as Record<string, string>)[o] ?? o
