// src/pages/hr/parentalClaimFacts.logic.ts
//
// A checklist of facts for a UIF parental, maternity or paternity claim. A fact sheet only: not the Department's form, no month count or entitlement is claimed.
export const CLAIM_NOTE = "A checklist of what the system holds for one person: their leave requests, recent payslips, ID number and the company's UIF reference. You complete and file the claim yourself. The months of payslips are your choice, not the form's rule."
export const canDownloadClaimFacts = (permissions: string[]) => permissions.includes("HR_SENSITIVE_READ") && permissions.includes("HR_MANAGE") && (permissions.includes("PAYROLL_READ") || permissions.includes("PAYROLL_RUN"))
export const monthsProblem = (text: string): string | null => {
  const n = Number(text.trim())
  return text.trim() === "" || !Number.isInteger(n) || n < 1 || n > 24 ? "Choose between 1 and 24 months of payslips." : null
}
export const claimFactsUrl = (employeeId: string, months: string) => `/api/v1/hr/parental-claim-facts/${encodeURIComponent(employeeId)}/file.csv?months=${Number(months.trim())}`
