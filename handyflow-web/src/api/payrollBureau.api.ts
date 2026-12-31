// src/api/payrollBureau.api.ts — staff-facing API client
// ADDITION: uploadDocument() was missing entirely — getEmployeeDocuments
// and downloadDocument existed (added when fixing the envelope-unwrap
// bug earlier), but nothing could ever add a document in the first
// place. Mirrors recruitmentAgencyApi.uploadCv()'s multipart pattern.
// UNVERIFIED: the exact field name for the document-type param
// ("docType" below) is a guess based on PayEmployeeDocumentResponse
// having a docType field — if the backend expects a different param
// name or a JSON body alongside the file part, this will 400 and need
// adjusting against the real CreatePayEmployeeDocumentRequest.
import type { LowerVat } from "../components/vat/companyVat"
import { apiClient } from "./client"
import type { AccessRow, CertificateRelease, ReleaseRequest } from "../types/payEmployeeAccess.types"
import type { FilingOverview, EvidenceFile, EvidenceKind, EvidenceOutcome } from "../types/payFilingEvidence.types"
import type { Correction, CandidateRun, RaiseCorrection } from "../types/payCorrections.types"
import type { DesignResponse, DesignSettings } from "../types/payDesign.types"
import type { ReportInfo, Report, ReportParams } from "../types/payReports.types"
import type { ClientLeave, LeaveRequest, LeaveType, CreateLeaveRequest, SaveLeaveType, AdjustLeave } from "../types/payLeave.types"
import type { PaymentOverview, RunPayments, PaymentReturn } from "../types/payPayments.types"
import type { ExceptionItem, ExceptionWorkspace } from "../types/payExceptions.types"
import type { InputPeriod, InputPeriodDetail, InputQueueRow, ImportPreview } from "../types/payInputs.types"
import type {
  PayEmployeeChange, EmailResult,
  PayClient, PayEmployee, PayRun, Payslip, PayDeadline, PayFeeNote, PortalAccessGrant,
  PayRunReview, BankFile, PayGroup, NextPeriod, PayComponent, EmployeeComponent, RunItem,
  Emp201, Emp501, PayPricing, PayCharge, Profitability,
  BureauDashboard, BureauRunRow, BureauDeadlineRow, BureauFeeNoteRow,
  BureauStaff, ServiceTerms, OnboardingStatus, ClientSla, BureauWorkload,
} from "../types/payrollBureau.types"

interface PageResponse<T> { content: T[]; totalElements: number; totalPages: number; number: number }

export const payrollBureauApi = {
  // Profile
  getProfile: () => apiClient.get("/api/v1/payroll-bureau/profile").then(r => r.data),
  upsertProfile: (body: any) => apiClient.put("/api/v1/payroll-bureau/profile", body).then(r => r.data),

  // Clients
  getClients: (page = 0, size = 50) =>
    apiClient.get(`/api/v1/payroll-bureau/clients?page=${page}&size=${size}`).then(r => r.data as PageResponse<PayClient>),
  getClient: (id: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${id}`).then(r => r.data as PayClient),
  createClient: (body: Partial<PayClient>) =>
    apiClient.post("/api/v1/payroll-bureau/clients", body).then(r => r.data as PayClient),
  updateClient: (id: string, body: Partial<PayClient>) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${id}`, body).then(r => r.data as PayClient),
  offboardClient: (id: string) => apiClient.post(`/api/v1/payroll-bureau/clients/${id}/offboard`).then(r => r.data),
  reactivateClient: (id: string) => apiClient.post(`/api/v1/payroll-bureau/clients/${id}/reactivate`).then(r => r.data),

  // Employees
  getEmployees: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/employees`).then(r => r.data as PayEmployee[]),
  createEmployee: (clientId: string, body: Partial<PayEmployee>) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/employees`, body).then(r => r.data as PayEmployee),
  updateEmployee: (clientId: string, employeeId: string, body: Partial<PayEmployee>) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/employees/${employeeId}`, body).then(r => r.data as PayEmployee),
  getEmployeeChanges: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/employee-changes`).then(r => r.data as PayEmployeeChange[]),
  decideEmployeeChange: (changeId: string, action: "approve" | "reject" | "cancel", note?: string) =>
    apiClient.post(`/api/v1/payroll-bureau/employee-changes/${changeId}/${action}`, action === "cancel" ? undefined : { note }).then(r => r.data as PayEmployeeChange),
  emailPayslips: (payRunId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/payslips/email`).then(r => r.data as EmailResult),
  downloadPayslipPdf: (payRunId: string, payslipId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/payslips/${payslipId}/pdf`, { responseType: "blob" }).then(r => r.data as Blob),

  // Pay runs
  getPayRuns: (clientId: string, page = 0) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/pay-runs?page=${page}`).then(r => r.data as PageResponse<PayRun>),
  createPayRun: (clientId: string, body: { periodStart: string; periodEnd: string; payDate: string; payGroupId?: string }) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/pay-runs`, body).then(r => r.data as PayRun),
  processPayRun: (payRunId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/process`).then(r => r.data as PayRun),
  // Pay groups
  getPayGroups: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/pay-groups`).then(r => r.data as PayGroup[]),
  createPayGroup: (clientId: string, body: { name: string; frequency: string; anchorDate?: string; payLagDays?: number }) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/pay-groups`, body).then(r => r.data as PayGroup),
  archivePayGroup: (groupId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-groups/${groupId}/archive`).then(r => r.data as PayGroup),
  nextPayPeriod: (groupId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-groups/${groupId}/next-period`).then(r => r.data as NextPeriod),
  assignPayGroup: (clientId: string, employeeId: string, payGroupId: string | null) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/employees/${employeeId}/pay-group`, { payGroupId }).then(r => r.data),

  // Pay components
  getPayComponents: () =>
    apiClient.get(`/api/v1/payroll-bureau/pay-components`).then(r => r.data as PayComponent[]),
  createPayComponent: (body: { code: string; name: string; role: string; sarsCode?: string }) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-components`, body).then(r => r.data as PayComponent),
  archivePayComponent: (id: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-components/${id}/archive`).then(r => r.data as PayComponent),
  getEmployeeComponents: (clientId: string, employeeId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/employees/${employeeId}/components`).then(r => r.data as EmployeeComponent[]),
  setEmployeeComponent: (clientId: string, employeeId: string, componentId: string, amount: number) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/employees/${employeeId}/components`, { componentId, amount }).then(r => r.data as EmployeeComponent[]),
  getRunItems: (payRunId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/items`).then(r => r.data as RunItem[]),
  setRunItem: (payRunId: string, body: { employeeId: string; componentId: string; amount: number; note?: string }) =>
    apiClient.put(`/api/v1/payroll-bureau/pay-runs/${payRunId}/items`, body).then(r => r.data as RunItem[]),
  removeRunItem: (payRunId: string, itemId: string) =>
    apiClient.delete(`/api/v1/payroll-bureau/pay-runs/${payRunId}/items/${itemId}`).then(r => r.data as RunItem[]),

  getBankFiles: (payRunId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/bank-files`).then(r => r.data as BankFile[]),
  createBankFile: (payRunId: string, reason?: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/bank-files`, { reason }).then(r => r.data as BankFile),
  downloadBankFile: (payRunId: string, fileId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/bank-files/${fileId}/download`, { responseType: "blob" }).then(r => r.data as Blob),
  downloadJournal: (payRunId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/journal`, { responseType: "blob" }).then(r => r.data as Blob),
  getPayRunReview: (payRunId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/review`).then(r => r.data as PayRunReview),
  reopenPayRun: (payRunId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/reopen`).then(r => r.data as PayRun),
  approvePayRun: (payRunId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/approve`).then(r => r.data as PayRun),
  finalisePayRun: (payRunId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/finalise`).then(r => r.data as PayRun),
  reversePayRun: (payRunId: string, reason: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/reverse`, { reason }).then(r => r.data as PayRun),
  getPayslips: (payRunId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/pay-runs/${payRunId}/payslips`).then(r => r.data as Payslip[]),

  // Deadlines
  getDeadlines: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/deadlines`).then(r => r.data as PayDeadline[]),
  generateDeadlines: (clientId: string, year: number) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/deadlines/generate?year=${year}`).then(r => r.data as PayDeadline[]),
  markDeadlineFiled: (deadlineId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/deadlines/${deadlineId}/mark-filed`).then(r => r.data as PayDeadline),

  // Billing
  getFeeNotes: (clientId: string, page = 0) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/fee-notes?page=${page}`).then(r => r.data as PageResponse<PayFeeNote>),
  generateFeeNote: (clientId: string, body: { payRunId: string; invoiceDate: string; dueDate: string; includeVat: boolean; lowerVat?: LowerVat[] }) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/fee-notes`, body).then(r => r.data as PayFeeNote),
  sendFeeNote: (feeNoteId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/fee-notes/${feeNoteId}/send`).then(r => r.data as PayFeeNote),
  recordPayment: (feeNoteId: string, body: { amount: number; paidDate: string; method?: string; reference?: string; bankAccountId?: string; idempotencyKey: string }) =>
    apiClient.post(`/api/v1/payroll-bureau/fee-notes/${feeNoteId}/payments`, body).then(r => r.data as PayFeeNote),

  attachProfileLogo: (file: File) => {
   const form = new FormData(); form.append("file", file)
    return apiClient.post(`/api/v1/{module}/profile/logo`, form,
      { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data)
  },
  downloadProfileLogo: () =>
    apiClient.get(`/api/v1/{module}/profile/logo`, { responseType: "blob" }).then(r => r.data as Blob),


  attachLogo: (clientId: string, file: File) => {
    const form = new FormData(); form.append("file", file)
    return apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/logo`, form,
      { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data as PayClient)
  },
  downloadLogo: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/logo`, { responseType: "blob" }).then(r => r.data as Blob),
  
  // Portal invites
  getPortalAccessGrants: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/portal-invites`).then(r => r.data as PortalAccessGrant[]),
  invitePortalUser: (clientId: string, email: string) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/portal-invites`, { email }).then(r => r.data as PortalAccessGrant),
  revokePortalAccess: (clientId: string, grantId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/portal-invites/${grantId}/revoke`).then(r => r.data as PortalAccessGrant),

  // Documents
  getEmployeeDocuments: (employeeId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/employees/${employeeId}/documents`).then(r => r.data),
  downloadDocument: (documentId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/documents/${documentId}/download`, { responseType: "blob" }).then(r => r.data as Blob),
  // NEW — see file header caveat on field naming.
  uploadDocument: (employeeId: string, file: File, docType: string) => {
    const form = new FormData()
    form.append("file", file)
    form.append("docType", docType)
    return apiClient.post(`/api/v1/payroll-bureau/employees/${employeeId}/documents`, form,
      { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data)
  },

  // SARS filing
  getEmp201s: (clientId: string, taxYear: number) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/emp201?taxYear=${taxYear}`).then(r => r.data as Emp201[]),
  getEmp201: (clientId: string, month: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/emp201/${month}`).then(r => r.data as Emp201),
  prepareEmp201: (clientId: string, month: string) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/emp201/${month}/prepare`).then(r => r.data as Emp201),
  fileEmp201: (clientId: string, month: string, reference: string) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/emp201/${month}/file`, { reference }).then(r => r.data as Emp201),
  setEtiClaim: (clientId: string, claimable: boolean, note: string) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/eti-claim`, { claimable, note }).then(r => r.data),
  setEmployeeEti: (clientId: string, employeeId: string, body: { idKind: string | null; domesticWorker: boolean; connectedPerson: boolean; belowMinimumWage: boolean; monthsPrior: number }) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/employees/${employeeId}/eti`, body).then(r => r.data),
  getEmp501: (clientId: string, period: string, taxYear: number) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/emp501?period=${period}&taxYear=${taxYear}`).then(r => r.data as Emp501),
  downloadEmp501WorkingPaper: (clientId: string, period: string, taxYear: number) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/emp501/working-paper?period=${period}&taxYear=${taxYear}`, { responseType: "blob" }).then(r => r.data as Blob),
  sendPayRunToClient: (payRunId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/pay-runs/${payRunId}/send-to-client`).then(r => r.data as PayRun),
  setClientApproval: (clientId: string, required: boolean) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/client-approval`, { required }).then(r => r.data as PayClient),
  setPayeMethod: (clientId: string, method: "PERIODIC" | "AVERAGING") =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/paye-method`, { method }).then(r => r.data as PayClient),
  cancelFeeNote: (feeNoteId: string, reason: string) =>
    apiClient.post(`/api/v1/payroll-bureau/fee-notes/${feeNoteId}/cancel`, { reason }).then(r => r.data as PayFeeNote),
  getPricing: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/pricing`).then(r => r.data as PayPricing),
  updatePricing: (clientId: string, body: { perEmployeeFee: number; minimumFee: number }) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/pricing`, body).then(r => r.data as PayPricing),
  addCharge: (clientId: string, body: { description: string; amount: number; billing: string }) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/charges`, body).then(r => r.data as PayCharge),
  archiveCharge: (clientId: string, chargeId: string) =>
    apiClient.delete(`/api/v1/payroll-bureau/clients/${clientId}/charges/${chargeId}`).then(() => undefined),
  getCostPerPayslip: () =>
    apiClient.get(`/api/v1/payroll-bureau/cost-per-payslip`).then(r => r.data as { costPerPayslip: number }),
  setCostPerPayslip: (costPerPayslip: number) =>
    apiClient.put(`/api/v1/payroll-bureau/cost-per-payslip`, { costPerPayslip }).then(r => r.data as { costPerPayslip: number }),
  getProfitability: (from: string, to: string) =>
    apiClient.get(`/api/v1/payroll-bureau/profitability?from=${from}&to=${to}`).then(r => r.data as Profitability),
  getStaff: () => apiClient.get(`/api/v1/payroll-bureau/staff`).then(r => r.data as BureauStaff[]),
  getServiceTerms: (clientId: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/service`).then(r => r.data as ServiceTerms),
  assignClient: (clientId: string, consultantUserId: string | null, reviewerUserId: string | null) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/assignment`, { consultantUserId, reviewerUserId }).then(r => r.data as ServiceTerms),
  setClientSla: (clientId: string, body: { servicePackage: string | null; inputsDays: number | null; reviewDays: number | null; approvalDays: number | null }) =>
    apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/sla`, body).then(r => r.data as ServiceTerms),
  getClientSla: (clientId: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/sla`).then(r => r.data as ClientSla),
  getOnboarding: (clientId: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/onboarding`).then(r => r.data as OnboardingStatus),
  activateClient: (clientId: string, acknowledgeIncomplete: boolean, note: string | null) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/activate`, { acknowledgeIncomplete, note }).then(r => r.data as OnboardingStatus),
  getWorkload: () => apiClient.get(`/api/v1/payroll-bureau/workload`).then(r => r.data as BureauWorkload),
  getInputPeriods: (clientId: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/input-periods`).then(r => r.data as InputPeriod[]),
  openInputPeriod: (clientId: string, body: { periodStart: string; periodEnd: string; payDate: string }) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/input-periods`, body).then(r => r.data as InputPeriod),
  getInputPeriod: (periodId: string) => apiClient.get(`/api/v1/payroll-bureau/input-periods/${periodId}`).then(r => r.data as InputPeriodDetail),
  acceptInputLine: (lineId: string) => apiClient.post(`/api/v1/payroll-bureau/input-lines/${lineId}/accept`).then(r => r.data as InputPeriodDetail),
  rejectInputLine: (lineId: string, reason: string) => apiClient.post(`/api/v1/payroll-bureau/input-lines/${lineId}/reject`, { reason }).then(r => r.data as InputPeriodDetail),
  reopenInputPeriod: (periodId: string) => apiClient.post(`/api/v1/payroll-bureau/input-periods/${periodId}/reopen`).then(r => r.data as InputPeriodDetail),
  closeInputPeriod: (periodId: string) => apiClient.post(`/api/v1/payroll-bureau/input-periods/${periodId}/close`).then(r => r.data as InputPeriodDetail),
  extendInputCutoff: (periodId: string, cutoffDate: string) => apiClient.put(`/api/v1/payroll-bureau/input-periods/${periodId}/cutoff`, { cutoffDate }).then(r => r.data as InputPeriodDetail),
  getFilingEvidence: () => apiClient.get(`/api/v1/payroll-bureau/filing-evidence`).then(r => r.data as FilingOverview),
  generateFilingDeadlines: (year: number) => apiClient.post(`/api/v1/payroll-bureau/filing-evidence/generate?year=${year}`).then(r => r.data as { clients: number }),
  recordFiling: (deadlineId: string, reference: string, filedOn: string) => apiClient.post(`/api/v1/payroll-bureau/filing-evidence/${deadlineId}/filing`, { reference, filedOn }).then(() => undefined),
  recordSarsPayment: (deadlineId: string, amount: number, paidOn: string, reference: string) => apiClient.post(`/api/v1/payroll-bureau/filing-evidence/${deadlineId}/payment`, { amount, paidOn, reference }).then(() => undefined),
  recordSarsOutcome: (deadlineId: string, outcome: EvidenceOutcome, note: string) => apiClient.post(`/api/v1/payroll-bureau/filing-evidence/${deadlineId}/outcome`, { outcome, note }).then(() => undefined),
  uploadEvidence: (deadlineId: string, kind: EvidenceKind, file: File) => {
    const form = new FormData(); form.append("file", file); form.append("kind", kind)
    return apiClient.post(`/api/v1/payroll-bureau/filing-evidence/${deadlineId}/files`, form).then(r => r.data as EvidenceFile)
  },
  downloadEvidence: (fileId: string) => apiClient.get(`/api/v1/payroll-bureau/filing-evidence/files/${fileId}/download`, { responseType: "blob" }).then(r => r.data as Blob),
  getCorrections: () => apiClient.get(`/api/v1/payroll-bureau/corrections`).then(r => r.data as Correction[]),
  raiseCorrection: (clientId: string, body: RaiseCorrection) => apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/corrections`, body).then(r => r.data as Correction),
  approveCorrection: (id: string, note?: string) => apiClient.post(`/api/v1/payroll-bureau/corrections/${id}/approve`, { note }).then(r => r.data as Correction),
  rejectCorrection: (id: string, note: string) => apiClient.post(`/api/v1/payroll-bureau/corrections/${id}/reject`, { note }).then(r => r.data as Correction),
  cancelCorrection: (id: string, note: string) => apiClient.post(`/api/v1/payroll-bureau/corrections/${id}/cancel`, { note }).then(r => r.data as Correction),
  getCorrectionRuns: (id: string) => apiClient.get(`/api/v1/payroll-bureau/corrections/${id}/runs`).then(r => r.data as CandidateRun[]),
  getDesign: (clientId: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/design`).then(r => r.data as DesignResponse),
  saveDesign: (clientId: string, body: DesignSettings) => apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/design`, body).then(r => r.data as DesignResponse),
  previewDesign: (clientId: string, document: "PAYSLIP" | "CERTIFICATE", body: DesignSettings) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/design/preview`, body, { params: { document }, responseType: "blob" }).then(r => r.data as Blob),
  downloadCertificateCopy: (clientId: string, employeeId: string, period: string, taxYear: number) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/emp501/certificates/${employeeId}/pdf`, { params: { period, taxYear }, responseType: "blob" }).then(r => r.data as Blob),
  getReportCatalogue: () => apiClient.get(`/api/v1/payroll-bureau/reports`).then(r => r.data as ReportInfo[]),
  runReport: (key: string, params: ReportParams) => apiClient.get(`/api/v1/payroll-bureau/reports/${key}`, { params }).then(r => r.data as Report),
  downloadReport: (key: string, format: "csv" | "pdf", params: ReportParams) =>
    apiClient.get(`/api/v1/payroll-bureau/reports/${key}/download`, { params: { ...params, format }, responseType: "blob" }).then(r => r.data as Blob),
  getLeaveRequests: () => apiClient.get(`/api/v1/payroll-bureau/leave/requests`).then(r => r.data as LeaveRequest[]),
  getClientLeave: (clientId: string) => apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/leave`).then(r => r.data as ClientLeave),
  saveLeaveType: (clientId: string, body: SaveLeaveType) => apiClient.put(`/api/v1/payroll-bureau/clients/${clientId}/leave/types`, body).then(r => r.data as LeaveType),
  createLeaveRequest: (clientId: string, body: CreateLeaveRequest) => apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/leave/requests`, body).then(r => r.data as LeaveRequest),
  approveLeave: (id: string, note?: string) => apiClient.post(`/api/v1/payroll-bureau/leave/requests/${id}/approve`, { note }).then(r => r.data as LeaveRequest),
  rejectLeave: (id: string, note: string) => apiClient.post(`/api/v1/payroll-bureau/leave/requests/${id}/reject`, { note }).then(r => r.data as LeaveRequest),
  cancelLeave: (id: string, note: string) => apiClient.post(`/api/v1/payroll-bureau/leave/requests/${id}/cancel`, { note }).then(r => r.data as LeaveRequest),
  adjustLeave: (clientId: string, body: AdjustLeave) => apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/leave/adjustments`, body).then(r => r.data as ClientLeave),
  applyInstalment: (id: string, runId: string) => apiClient.post(`/api/v1/payroll-bureau/correction-instalments/${id}/apply`, { runId }).then(r => r.data as Correction),
  unapplyInstalment: (id: string) => apiClient.post(`/api/v1/payroll-bureau/correction-instalments/${id}/unapply`).then(r => r.data as Correction),
  getPayments: () => apiClient.get(`/api/v1/payroll-bureau/payments`).then(r => r.data as PaymentOverview),
  getRunPayments: (runId: string) => apiClient.get(`/api/v1/payroll-bureau/pay-runs/${runId}/payments`).then(r => r.data as RunPayments),
  markFileSent: (fileId: string) => apiClient.post(`/api/v1/payroll-bureau/bank-files/${fileId}/sent`).then(() => undefined),
  markFilePaid: (fileId: string, paidOn: string, reference: string) => apiClient.post(`/api/v1/payroll-bureau/bank-files/${fileId}/paid`, { paidOn, reference }).then(() => undefined),
  unsendFile: (fileId: string, reason: string) => apiClient.post(`/api/v1/payroll-bureau/bank-files/${fileId}/unsend`, { reason }).then(() => undefined),
  recordPaymentReturn: (runId: string, employeeId: string, reason: string) => apiClient.post(`/api/v1/payroll-bureau/pay-runs/${runId}/payment-returns`, { employeeId, reason }).then(r => r.data as PaymentReturn),
  repayReturn: (id: string, repaidOn: string, reference: string) => apiClient.post(`/api/v1/payroll-bureau/payment-returns/${id}/repaid`, { repaidOn, reference }).then(r => r.data as PaymentReturn),
  getExceptions: () => apiClient.get(`/api/v1/payroll-bureau/exceptions`).then(r => r.data as ExceptionWorkspace),
  getRunExceptions: (runId: string) => apiClient.get(`/api/v1/payroll-bureau/pay-runs/${runId}/exceptions`).then(r => r.data as ExceptionItem[]),
  explainException: (id: string, note: string) => apiClient.post(`/api/v1/payroll-bureau/exceptions/${id}/explain`, { note }).then(r => r.data as ExceptionItem),
  reopenException: (id: string) => apiClient.post(`/api/v1/payroll-bureau/exceptions/${id}/reopen`).then(r => r.data as ExceptionItem),
  getInputQueue: () => apiClient.get(`/api/v1/payroll-bureau/inputs/queue`).then(r => r.data as InputQueueRow[]),
  importEmployees: (clientId: string, file: File, commit: boolean) => {
    const form = new FormData(); form.append("file", file)
    return apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/import/employees?commit=${commit}`, form).then(r => r.data as ImportPreview)
  },
  getDashboard: () =>
    apiClient.get(`/api/v1/payroll-bureau/dashboard`).then(r => r.data as BureauDashboard),
  getBureauRuns: (from: string, to: string, status?: string) =>
    apiClient.get(`/api/v1/payroll-bureau/runs?from=${from}&to=${to}${status ? `&status=${status}` : ""}`).then(r => r.data as BureauRunRow[]),
  getBureauDeadlines: (from: string, to: string) =>
    apiClient.get(`/api/v1/payroll-bureau/deadlines?from=${from}&to=${to}`).then(r => r.data as BureauDeadlineRow[]),
  getBureauFeeNotes: (from: string, to: string) =>
    apiClient.get(`/api/v1/payroll-bureau/fee-notes?from=${from}&to=${to}`).then(r => r.data as BureauFeeNoteRow[]),

  // ---- employee self-service (bureau side) ----
  getSelfService: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/self-service`).then(r => r.data as AccessRow[]),
  inviteEmployee: (clientId: string, employeeId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/self-service/employees/${employeeId}/invite`).then(r => r.data as AccessRow),
  revokeEmployeeAccess: (clientId: string, accessId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/self-service/access/${accessId}/revoke`).then(r => r.data),
  getCertificateReleases: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/clients/${clientId}/self-service/releases`).then(r => r.data as CertificateRelease[]),
  releaseCertificates: (clientId: string, body: ReleaseRequest) =>
    apiClient.post(`/api/v1/payroll-bureau/clients/${clientId}/self-service/releases`, body).then(r => r.data as CertificateRelease),
  unreleaseCertificates: (clientId: string, period: string, taxYear: number) =>
    apiClient.delete(`/api/v1/payroll-bureau/clients/${clientId}/self-service/releases`, { params: { period, taxYear } }).then(r => r.data),
}
