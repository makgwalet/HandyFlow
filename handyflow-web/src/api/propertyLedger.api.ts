// src/api/propertyLedger.api.ts
// Property: rent ledger, billing run, arrears, deposits, notices, emails (server packs PR-2 to PR-5).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: { data?: T } & Record<string, unknown> }): T => ((r.data as { data?: T })?.data ?? (r.data as unknown as T))

export interface TxRow {
  id: string; type: "CHARGE" | "RECEIPT" | "CREDIT" | "REVERSAL"; chargeType: string | null; date: string; dueDate: string | null
  description: string | null; reference: string | null; method: string | null; excl: number; vat: number; amount: number
  allocated: number; owing: number | null; reversed: boolean; reason: string | null; invoiceNumber: string | null; runningBalance: number
}
export interface Ledger { leaseId: string; balance: number; owing: number; credit: number; overdue: number; rows: TxRow[] }
export interface BillingLine { leaseId: string; lessee: string; unit: string; chargeType: string; description: string; excl: number; vat: number; gross: number; dueDate: string; status: string; note: string | null }
export interface BillingPreview { year: number; month: number; lines: BillingLine[]; newCharges: number; skipped: number; totalExcl: number; totalVat: number; totalGross: number }
export interface BillingRun { id: string; year: number; month: number; status: string; leasesSeen: number; chargesMade: number; skipped: number; failed: number; totalAmount: number; failures: string[] }
export interface ArrearsRow { leaseId: string; lessee: string; unit: string; email: string | null; overdue: number; current: number; oldestDaysOverdue: number; bucket: string }
export interface Recurring { id: string; leaseId: string; chargeType: string; description: string; amount: number; vatTreatment: string; startDate: string; endDate: string | null; active: boolean }
export interface LedgerSettings { graceDays: number; arAccountCode: string; rentAccountCode: string; otherIncomeCode: string; vatAccountCode: string; depositAccountCode: string; depositInterestCode: string; autoBilling: boolean }
export interface CommsSettings { remindersEnabled: boolean; reminderSteps: string; digestEnabled: boolean; notifyEmail: string | null; replyToEmail: string | null }
export interface MessageRow { id: string; kind: string; subject: string; toEmail: string; status: string; error: string | null; at: string }

export interface Deduction { id: string; item: string; reason: string; evidence: string; amount: number }
export interface DepositStatement {
  leaseId: string; lessee: string; unit: string; required: number; held: number; interest: number; deductions: number; refundIfSettledToday: number
  status: "NOT_PAID" | "PART_PAID" | "HELD" | "SETTLED"; leaseEnd: string | null; refundDeadline: string | null; refundOverdue: boolean
  deductionItems: Deduction[]; interestMonths: { month: string; ratePercent: number | null; interest: number; closing: number }[]
  settlement: { settledOn: string; held: number; interest: number; deductions: number; applied: number; shortfall: number; refunded: number; refundDue: string } | null
  warnings: string[]
}
export interface DepositRow { leaseId: string; lessee: string; unit: string; required: number; held: number; interest: number; status: string; leaseEnd: string | null; refundDeadline: string | null; refundOverdue: boolean }
export interface Rate { effectiveFrom: string; annualPercent: number; note: string | null }
export interface Notice { id: string; type: "CPA_EXPIRY" | "TENANT_CANCELLATION" | "BREACH"; number: string; givenOn: string; channel: string; termEnd: string | null; windowFrom: string | null; windowTo: string | null; timing: string | null; effectiveDate: string | null; proposedRent: number | null; details: string | null; status: string; warning: string | null }
export interface CpaStatus { leaseId: string; applies: boolean; endDate: string | null; windowFrom: string | null; windowTo: string | null; timingToday: string | null; businessDaysLeft: number; expiryNotice: Notice | null; proposedRent: number | null; message: string }

/** The server answers 202 when the action must be approved by a second person first. */
export interface Pending { pendingApproval: true; id: string }
export const isPending = (r: unknown): r is Pending => !!r && typeof r === "object" && (r as Pending).pendingApproval === true
const gated = <T,>(r: { status?: number; data?: { data?: T } & Record<string, unknown> }): T | Pending =>
  r.status === 202 ? { pendingApproval: true, id: String((r.data as { data?: unknown })?.data ?? "") } : d<T>(r)

export interface GovSettings { approveWaiverOver: number | null; approveRefundOver: number | null; approveRentChange: boolean; retentionYears: number }
export interface Approval { id: string; kind: string; leaseId: string; lessee: string | null; summary: string; amount: number | null; status: string; requestedBy: string; requestedAt: string; decidedBy: string | null; decidedAt: string | null; note: string | null }
export interface ExportLogRow { id: string; kind: string; leaseId: string | null; byUser: string | null; at: string; note: string | null }

export const governanceApi = {
  settings: async () => d<GovSettings>(await apiClient.get(`${B}/governance/settings`)),
  saveSettings: async (b: GovSettings) => d<GovSettings>(await apiClient.put(`${B}/governance/settings`, b)),
  approvals: async (status?: string) => { const x = d<Approval[]>(await apiClient.get(`${B}/approvals`, { params: status ? { status } : {} })); return Array.isArray(x) ? x : [] },
  approve: async (id: string, note?: string) => { await apiClient.post(`${B}/approvals/${id}/approve`, { note }) },
  reject: async (id: string, note?: string) => { await apiClient.post(`${B}/approvals/${id}/reject`, { note }) },
  exportLog: async () => { const x = d<ExportLogRow[]>(await apiClient.get(`${B}/popia/export-log`)); return Array.isArray(x) ? x : [] },
  runRetention: async () => d<{ anonymised: number; checked: number }>(await apiClient.post(`${B}/popia/retention/run`)),
}

export const propertyApi = {
  ledger: async (leaseId: string) => d<Ledger>(await apiClient.get(`${B}/leases/${leaseId}/ledger`)),
  receive: async (leaseId: string, body: { amount: number; paidDate: string; method?: string; reference?: string; bankAccountId?: string; chargeId?: string }) =>
    d<{ receiptId: string; allocated: number; credit: number }>(await apiClient.post(`${B}/leases/${leaseId}/receipts`, body)),
  charge: async (leaseId: string, body: { chargeType: string; description: string; amount: number; dueDate: string; vatTreatment?: string }) => d<unknown>(await apiClient.post(`${B}/leases/${leaseId}/charges`, body)),
  credit: async (leaseId: string, body: { chargeId: string; amount: number; reason: string }) => gated(await apiClient.post(`${B}/leases/${leaseId}/credits`, body)),
  reverse: async (leaseId: string, txId: string, reason: string) => d<unknown>(await apiClient.post(`${B}/leases/${leaseId}/transactions/${txId}/reverse`, { reason })),
  recurring: async (leaseId: string) => d<Recurring[]>(await apiClient.get(`${B}/leases/${leaseId}/recurring-charges`)),
  addRecurring: async (leaseId: string, body: { chargeType: string; description: string; amount: number; startDate: string; endDate?: string; vatTreatment?: string }) => d<Recurring>(await apiClient.post(`${B}/leases/${leaseId}/recurring-charges`, body)),
  stopRecurring: async (leaseId: string, id: string) => apiClient.delete(`${B}/leases/${leaseId}/recurring-charges/${id}`),

  billingPreview: async (year: number, month: number) => d<BillingPreview>(await apiClient.get(`${B}/billing/preview`, { params: { year, month } })),
  billingRun: async (year: number, month: number) => d<BillingRun>(await apiClient.post(`${B}/billing/run`, null, { params: { year, month } })),
  billingRuns: async () => d<BillingRun[]>(await apiClient.get(`${B}/billing/runs`)),
  arrears: async () => d<ArrearsRow[]>(await apiClient.get(`${B}/arrears`)),

  settings: async () => d<LedgerSettings>(await apiClient.get(`${B}/settings`)),
  saveSettings: async (body: LedgerSettings) => d<LedgerSettings>(await apiClient.put(`${B}/settings`, body)),
  commsSettings: async () => d<CommsSettings>(await apiClient.get(`${B}/comms/settings`)),
  saveCommsSettings: async (body: CommsSettings) => d<CommsSettings>(await apiClient.put(`${B}/comms/settings`, body)),
  runReminders: async () => d<{ sent: number; skipped: number; failed: number }>(await apiClient.post(`${B}/comms/reminders/run`)),
  sendDigest: async () => d<{ sent: number }>(await apiClient.post(`${B}/comms/digest/send`)),
  messages: async (leaseId: string) => d<MessageRow[]>(await apiClient.get(`${B}/leases/${leaseId}/messages`)),
  sendStatement: async (leaseId: string) => d<MessageRow>(await apiClient.post(`${B}/leases/${leaseId}/statement/send`)),

  depositRegister: async () => d<DepositRow[]>(await apiClient.get(`${B}/deposits`)),
  deposit: async (leaseId: string) => d<DepositStatement>(await apiClient.get(`${B}/leases/${leaseId}/deposit`)),
  addDeduction: async (leaseId: string, body: { item: string; reason: string; evidence: string; amount: number }) => d<Deduction>(await apiClient.post(`${B}/leases/${leaseId}/deposit/deductions`, body)),
  removeDeduction: async (leaseId: string, id: string) => apiClient.delete(`${B}/leases/${leaseId}/deposit/deductions/${id}`),
  settleDeposit: async (leaseId: string, body: { outgoingInspectionAttended: boolean; restoredOn?: string; bankAccountId?: string }) => gated<DepositStatement>(await apiClient.post(`${B}/leases/${leaseId}/deposit/settle`, body)),
  rates: async () => d<Rate[]>(await apiClient.get(`${B}/deposits/rates`)),
  addRate: async (body: { effectiveFrom: string; annualPercent: number; note?: string }) => d<Rate>(await apiClient.post(`${B}/deposits/rates`, body)),

  cpa: async (leaseId: string) => d<CpaStatus>(await apiClient.get(`${B}/leases/${leaseId}/cpa`)),
  notices: async (leaseId: string) => d<Notice[]>(await apiClient.get(`${B}/leases/${leaseId}/notices`)),
  giveNotice: async (leaseId: string, kind: "expiry" | "cancellation" | "breach", body: { givenOn?: string; channel?: string; details?: string }) => d<Notice>(await apiClient.post(`${B}/leases/${leaseId}/notices/${kind}`, body)),
  sendNotice: async (leaseId: string, noticeId: string) => d<MessageRow>(await apiClient.post(`${B}/leases/${leaseId}/notices/${noticeId}/send`)),
  cancelForBreach: async (leaseId: string, noticeId: string) => apiClient.post(`${B}/leases/${leaseId}/notices/${noticeId}/cancel-for-breach`),
}

/** PDF download links (all GET, PROPERTY_READ). */
export const pdfPath = {
  statement: (leaseId: string) => `${B}/leases/${leaseId}/statement/pdf`,
  receipt: (leaseId: string, id: string) => `${B}/leases/${leaseId}/receipts/${id}/pdf`,
  invoice: (leaseId: string, id: string) => `${B}/leases/${leaseId}/charges/${id}/invoice/pdf`,
  deposit: (leaseId: string) => `${B}/leases/${leaseId}/deposit/pdf`,
  notice: (leaseId: string, id: string) => `${B}/leases/${leaseId}/notices/${id}/pdf`,
  arrears: () => `${B}/reports/arrears/pdf`,
}
