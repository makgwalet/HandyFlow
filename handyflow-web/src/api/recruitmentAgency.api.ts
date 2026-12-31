// src/api/recruitmentAgency.api.ts — staff-facing API client
import type { LowerVat } from "../components/vat/companyVat"
import { apiClient } from "./client"
import type { PublicInterview, InterviewResultInput, CandidateTimeline, ClientFeedback, ClientFeedbackInput, Assessment, AssessmentInput, TempInvoiceRow, TempAssignment, TempAssignmentInput, Timesheet, PendingTimesheet, ClientBillable, CvSuggestions, SavedSearch, ClientPlacementRow, Interview, BookedInterview, BookInterviewInput, CandidateMessage, MessageChannel,
  AgencyClient, Requisition, Candidate, Placement, StageHistory, AgencyInvoice, CreditNote, CandidateAccess, RoleVisibility, PortalAccessGrant,
  Agreement, AgreementInput, Consent, ConsentStatement, Application,
  AdvertCheck, RequisitionBriefData, CandidateProfileData, ClientProfileData, ClientContact, ClientInteraction, AgencyDashboard, PipelineCard, RoleRow, InvoiceRow, ReportInfo, ReportTable, Refund, ErasureRequestRow, RoleMatches,
} from "../types/recruitmentAgency.types"

export type PoolView = "AVAILABLE" | "IN_PROCESS" | "PLACED" | "DNC" | "ALL"
export type PoolSort = "recent" | "name" | "experience" | "added"
export interface PoolFilters { city: string; province: string; notice: string; workAuth: string; minYears: string; hasCv: boolean; skills: string }
export const NO_FILTERS: PoolFilters = { city: "", province: "", notice: "", workAuth: "", minYears: "", hasCv: false, skills: "" }
const filterQuery = (f: PoolFilters) =>
  `&city=${encodeURIComponent(f.city)}&province=${encodeURIComponent(f.province)}&notice=${f.notice}&workAuth=${f.workAuth}` +
  `${f.minYears ? `&minYears=${encodeURIComponent(f.minYears)}` : ""}&hasCv=${f.hasCv}&skills=${encodeURIComponent(f.skills)}`
interface PageResponse<T> { content: T[]; totalElements: number; totalPages: number; number: number }

export const recruitmentAgencyApi = {
  // Profile
  getProfile: () => apiClient.get("/api/v1/recruitment-agency/profile").then(r => r.data),
  upsertProfile: (body: any) => apiClient.put("/api/v1/recruitment-agency/profile", body).then(r => r.data),

  // Clients
  getClients: (page = 0, size = 50) =>
    apiClient.get(`/api/v1/recruitment-agency/clients?page=${page}&size=${size}`).then(r => r.data as PageResponse<AgencyClient>),
  createClient: (body: Partial<AgencyClient>) =>
    apiClient.post("/api/v1/recruitment-agency/clients", body).then(r => r.data as AgencyClient),
  updateClient: (id: string, body: Partial<AgencyClient>) =>
    apiClient.put(`/api/v1/recruitment-agency/clients/${id}`, body).then(r => r.data as AgencyClient),
  deactivateClient: (id: string) => apiClient.post(`/api/v1/recruitment-agency/clients/${id}/deactivate`).then(r => r.data),
  reactivateClient: (id: string) => apiClient.post(`/api/v1/recruitment-agency/clients/${id}/reactivate`).then(r => r.data),

  // Client profile
  getClientProfile: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${id}/profile`).then(r => r.data as ClientProfileData),
  // Interviews and the message log
  getRoleInterviews: (requisitionId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${requisitionId}/interviews`).then(r => r.data as Interview[]),
  getCandidateInterviews: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/interviews`).then(r => r.data as Interview[]),
  getUpcomingInterviews: (days = 14) =>
    apiClient.get(`/api/v1/recruitment-agency/interviews/upcoming`, { params: { days } }).then(r => r.data as Interview[]),
  bookInterview: (requisitionId: string, body: BookInterviewInput) =>
    apiClient.post(`/api/v1/recruitment-agency/requisitions/${requisitionId}/interviews`, body).then(r => r.data as BookedInterview),
  rescheduleInterview: (id: string, body: Omit<BookInterviewInput, "candidateId" | "round" | "sendInvite"> & { notifyCandidate?: boolean }) =>
    apiClient.put(`/api/v1/recruitment-agency/interviews/${id}`, body).then(r => r.data as BookedInterview),
  finishInterview: (id: string, outcome: "done" | "cancel" | "no-show", notes?: string, notifyCandidate = false, result?: InterviewResultInput) =>
    apiClient.post(`/api/v1/recruitment-agency/interviews/${id}/${outcome}`, { notes, notifyCandidate, result }).then(r => r.data as Interview),
  saveInterviewResult: (id: string, result: InterviewResultInput) =>
    apiClient.put(`/api/v1/recruitment-agency/interviews/${id}/result`, result).then(r => r.data as Interview),
  sendInterviewInvite: (id: string) =>
    apiClient.post(`/api/v1/recruitment-agency/interviews/${id}/invite`).then(r => r.data as Interview),
  sendInterviewSms: (id: string) =>
    apiClient.post(`/api/v1/recruitment-agency/interviews/${id}/sms`).then(r => r.data as Interview),
  getInterviewReply: (token: string) =>
    apiClient.get(`/api/v1/recruitment-agency/public/interview-reply/${encodeURIComponent(token)}`).then(r => r.data as PublicInterview),
  answerInterviewReply: (token: string, answer: "CONFIRMED" | "DECLINED", note?: string) =>
    apiClient.post(`/api/v1/recruitment-agency/public/interview-reply/${encodeURIComponent(token)}`, { answer, note }).then(r => r.data as PublicInterview),
  getCandidateMessages: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/messages`).then(r => r.data as CandidateMessage[]),
  logCandidateMessage: (candidateId: string, body: { requisitionId?: string; channel: MessageChannel; direction: "SENT" | "RECEIVED"; summary: string; occurredAt?: string }) =>
    apiClient.post(`/api/v1/recruitment-agency/candidates/${candidateId}/messages`, body).then(r => r.data as CandidateMessage),

  getSavedSearches: () =>
    apiClient.get(`/api/v1/recruitment-agency/saved-searches`).then(r => r.data as SavedSearch[]),
  saveSearch: (name: string, f: PoolFilters) =>
    apiClient.put(`/api/v1/recruitment-agency/saved-searches`, {
      name, city: f.city, province: f.province, notice: f.notice, workAuth: f.workAuth,
      minYears: f.minYears ? Number(f.minYears) : null, hasCv: f.hasCv, skills: f.skills,
    }).then(r => r.data as SavedSearch),
  deleteSavedSearch: (id: string) =>
    apiClient.delete(`/api/v1/recruitment-agency/saved-searches/${id}`).then(r => r.data),

  getClientPlacements: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${id}/placements`).then(r => r.data as ClientPlacementRow[]),
  updateClientDetails: (id: string, body: Record<string, string | null | undefined>) =>
    apiClient.put(`/api/v1/recruitment-agency/clients/${id}/details`, body).then(r => r.data),
  addClientContact: (id: string, body: Partial<ClientContact>) =>
    apiClient.post(`/api/v1/recruitment-agency/clients/${id}/contacts`, body).then(r => r.data as ClientContact),
  updateClientContact: (id: string, contactId: string, body: Partial<ClientContact>) =>
    apiClient.put(`/api/v1/recruitment-agency/clients/${id}/contacts/${contactId}`, body).then(r => r.data as ClientContact),
  removeClientContact: (id: string, contactId: string) =>
    apiClient.delete(`/api/v1/recruitment-agency/clients/${id}/contacts/${contactId}`).then(r => r.data),
  getClientInteractions: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${id}/interactions`).then(r => r.data as ClientInteraction[]),
  logClientInteraction: (id: string, body: { contactId?: string; kind: string; summary: string; occurredAt?: string; followUpOn?: string }) =>
    apiClient.post(`/api/v1/recruitment-agency/clients/${id}/interactions`, body).then(r => r.data as ClientInteraction),

  // Candidate profile
  getCandidateProfile: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${id}/profile`).then(r => r.data as CandidateProfileData),
  updateCandidateProfile: (id: string, body: Record<string, unknown>) =>
    apiClient.put(`/api/v1/recruitment-agency/candidates/${id}/profile`, body).then(r => r.data as CandidateProfileData),

  // Role brief and advert check
  getRequisitionBrief: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${id}/brief`).then(r => r.data as RequisitionBriefData),
  createRequisitionBrief: (body: Record<string, unknown>) =>
    apiClient.post("/api/v1/recruitment-agency/requisitions/brief", body).then(r => r.data as RequisitionBriefData),
  updateRequisitionBrief: (id: string, body: Record<string, unknown>) =>
    apiClient.put(`/api/v1/recruitment-agency/requisitions/${id}/brief`, body).then(r => r.data as RequisitionBriefData),
  checkAdvert: (body: Record<string, unknown>, requisitionId?: string) =>
    apiClient.post(`/api/v1/recruitment-agency/requisitions/advert-check${requisitionId ? `?requisitionId=${requisitionId}` : ""}`, body)
      .then(r => r.data as { check: AdvertCheck; advertPreview: string }),
  getClientContacts: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${id}/contacts`).then(r => r.data as ClientContact[]),

  // Requisitions
  getRequisitionsForClient: (clientId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${clientId}/requisitions`).then(r => r.data as Requisition[]),
  getRequisition: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${id}`).then(r => r.data as Requisition),
  createRequisition: (body: Partial<Requisition> & { clientId: string; title: string }) =>
    apiClient.post("/api/v1/recruitment-agency/requisitions", body).then(r => r.data as Requisition),
  cancelRequisition: (id: string) => apiClient.post(`/api/v1/recruitment-agency/requisitions/${id}/cancel`).then(r => r.data),
  updateRequisition: (id: string, body: { title: string; description?: string; salaryMin?: number; salaryMax?: number; location?: string; employmentType?: string; targetStartDate?: string; notes?: string }) =>
    apiClient.put(`/api/v1/recruitment-agency/requisitions/${id}`, body).then(r => r.data as Requisition),
  reopenRequisition: (id: string) =>
    apiClient.post(`/api/v1/recruitment-agency/requisitions/${id}/reopen`).then(r => r.data as Requisition),

  // Candidates — agency-wide pool, NOT client-scoped
  // Pickers (add to a role, apply to a role) search everyone, so they ask for the ALL view.
  searchCandidates: (search: string, page = 0) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates?search=${encodeURIComponent(search)}&view=ALL&size=50&page=${page}`).then(r => r.data as PageResponse<Candidate>),
  // The pool screen: one view, one sort, one page at a time, narrowed by filters.
  candidatePool: (p: { search: string; view: PoolView; sort: PoolSort; page: number; size: number; filters: PoolFilters }) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates?search=${encodeURIComponent(p.search)}&view=${p.view}&sort=${p.sort}&page=${p.page}&size=${p.size}${filterQuery(p.filters)}`).then(r => r.data as PageResponse<Candidate>),
  candidatePoolCounts: (search: string, filters: PoolFilters) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/counts?search=${encodeURIComponent(search)}${filterQuery(filters)}`).then(r => r.data as Record<PoolView, number>),
  getRoleMatches: (requisitionId: string, limit = 20) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${requisitionId}/matches?limit=${limit}`).then(r => r.data as RoleMatches),
  createCandidate: (body: Partial<Candidate>) =>
    apiClient.post("/api/v1/recruitment-agency/candidates", body).then(r => r.data as Candidate),
  uploadCv: (candidateId: string, file: File) => {
    const form = new FormData()
    form.append("file", file)
    return apiClient.post(`/api/v1/recruitment-agency/candidates/${candidateId}/cv`, form,
      { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data as Candidate)
  },
  // Assessments
  getAssessments: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/assessments`).then(r => r.data as Assessment[]),
  createAssessment: (candidateId: string, body: AssessmentInput) =>
    apiClient.post(`/api/v1/recruitment-agency/candidates/${candidateId}/assessments`, body).then(r => r.data as Assessment),
  updateAssessment: (id: string, body: AssessmentInput) =>
    apiClient.put(`/api/v1/recruitment-agency/assessments/${id}`, body).then(r => r.data as Assessment),
  uploadAssessmentFile: (id: string, file: File) => {
    const form = new FormData()
    form.append("file", file)
    return apiClient.post(`/api/v1/recruitment-agency/assessments/${id}/file`, form, { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data as Assessment)
  },
  downloadAssessmentFile: (id: string) =>
    apiClient.get(`/api/v1/recruitment-agency/assessments/${id}/file`, { responseType: "blob" }).then(r => r.data as Blob),
  getCandidateTimeline: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/timeline`).then(r => r.data as CandidateTimeline),
  // Client feedback on a candidate
  getClientFeedback: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/client-feedback`).then(r => r.data as ClientFeedback[]),
  recordClientFeedback: (candidateId: string, body: ClientFeedbackInput) =>
    apiClient.post(`/api/v1/recruitment-agency/candidates/${candidateId}/client-feedback`, body).then(r => r.data as ClientFeedback),
  // Temp staffing
  getTempAssignments: (status = "") =>
    apiClient.get(`/api/v1/recruitment-agency/temp/assignments?status=${status}`).then(r => r.data as TempAssignment[]),
  createTempAssignment: (body: TempAssignmentInput) =>
    apiClient.post(`/api/v1/recruitment-agency/temp/assignments`, body).then(r => r.data as TempAssignment),
  updateTempAssignment: (id: string, body: TempAssignmentInput) =>
    apiClient.put(`/api/v1/recruitment-agency/temp/assignments/${id}`, body).then(r => r.data as TempAssignment),
  endTempAssignment: (id: string, endDate: string | null) =>
    apiClient.post(`/api/v1/recruitment-agency/temp/assignments/${id}/end`, { endDate }).then(r => r.data as TempAssignment),
  getTimesheets: (assignmentId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/temp/assignments/${assignmentId}/timesheets`).then(r => r.data as Timesheet[]),
  saveTimesheet: (assignmentId: string, weekStart: string, hours: number[], notes: string | null, extraHolidays: boolean[]) =>
    apiClient.put(`/api/v1/recruitment-agency/temp/assignments/${assignmentId}/timesheets/${weekStart}`, { hours, notes, extraHolidays }).then(r => r.data as Timesheet),
  submitTimesheet: (assignmentId: string, weekStart: string) =>
    apiClient.post(`/api/v1/recruitment-agency/temp/assignments/${assignmentId}/timesheets/${weekStart}/submit`, {}).then(r => r.data as Timesheet),
  approveTimesheet: (assignmentId: string, weekStart: string) =>
    apiClient.post(`/api/v1/recruitment-agency/temp/assignments/${assignmentId}/timesheets/${weekStart}/approve`, {}).then(r => r.data as Timesheet),
  rejectTimesheet: (assignmentId: string, weekStart: string, reason: string) =>
    apiClient.post(`/api/v1/recruitment-agency/temp/assignments/${assignmentId}/timesheets/${weekStart}/reject`, { reason }).then(r => r.data as Timesheet),
  getPendingTimesheets: () =>
    apiClient.get(`/api/v1/recruitment-agency/temp/timesheets/pending`).then(r => r.data as PendingTimesheet[]),
  invoiceTempClient: (clientId: string, body: { invoiceDate: string; dueDate: string | null; includeVat: boolean; lowerVat?: LowerVat[]; throughWeekStart: string | null }) =>
    apiClient.post(`/api/v1/recruitment-agency/temp/clients/${clientId}/invoice`, body).then(r => r.data as AgencyInvoice),
  getTempInvoices: () =>
    apiClient.get(`/api/v1/recruitment-agency/temp/invoices`).then(r => r.data as TempInvoiceRow[]),
  downloadTempSchedule: (invoiceId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/temp/invoices/${invoiceId}/schedule`, { responseType: "blob" }).then(r => r.data as Blob),
  downloadTempPayroll: (from: string, to: string) =>
    apiClient.get(`/api/v1/recruitment-agency/temp/payroll-export?from=${from}&to=${to}`, { responseType: "blob" }).then(r => r.data as Blob),
  getBillable: () =>
    apiClient.get(`/api/v1/recruitment-agency/temp/billable`).then(r => r.data as ClientBillable[]),

  getCvSuggestions: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/cv-suggestions`).then(r => r.data as CvSuggestions),
  downloadCv: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/cv`, { responseType: "blob" }).then(r => r.data as Blob),

  // Placements / pipeline
  submitCandidate: (requisitionId: string, candidateId: string) =>
    apiClient.post(`/api/v1/recruitment-agency/requisitions/${requisitionId}/submit-candidate`, { candidateId }).then(r => r.data as Placement),
  getPlacements: (requisitionId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${requisitionId}/placements`).then(r => r.data as Placement[]),
  advanceStage: (placementId: string, toStage: string, notes?: string) =>
    apiClient.post(`/api/v1/recruitment-agency/placements/${placementId}/advance-stage`, { toStage, notes }).then(r => r.data as Placement),
  markPlaced: (placementId: string, offeredSalary: number) =>
    apiClient.post(`/api/v1/recruitment-agency/placements/${placementId}/mark-placed`, { offeredSalary }).then(r => r.data as Placement),
  failGuarantee: (placementId: string, reason: string) =>
    apiClient.post(`/api/v1/recruitment-agency/placements/${placementId}/fail-guarantee`, { reason }).then(r => r.data as Placement),
  getStageHistory: (placementId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/placements/${placementId}/stage-history`).then(r => r.data as StageHistory[]),


  // Billing
  generateInvoice: (placementId: string, body: { invoiceDate: string; dueDate?: string; includeVat: boolean; lowerVat?: LowerVat[] }) =>
    apiClient.post(`/api/v1/recruitment-agency/placements/${placementId}/invoice`, body).then(r => r.data as AgencyInvoice),
  getInvoices: (clientId: string, page = 0) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${clientId}/invoices?page=${page}`).then(r => r.data as PageResponse<AgencyInvoice>),
  sendInvoice: (id: string) => apiClient.post(`/api/v1/recruitment-agency/invoices/${id}/send`).then(r => r.data as AgencyInvoice),
  getCandidateAccess: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/portal-access`).then(r => r.data as CandidateAccess[]),
  inviteCandidate: (candidateId: string) =>
    apiClient.post(`/api/v1/recruitment-agency/candidates/${candidateId}/portal-access`).then(r => r.data as CandidateAccess),
  revokeCandidateAccess: (grantId: string) =>
    apiClient.post(`/api/v1/recruitment-agency/candidate-portal-access/${grantId}/revoke`).then(r => r.data as CandidateAccess),
  getRoleVisibility: (requisitionId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${requisitionId}/candidate-visibility`).then(r => r.data as RoleVisibility),
  setRoleVisibility: (requisitionId: string, body: { visible: boolean; summary: string }) =>
    apiClient.put(`/api/v1/recruitment-agency/requisitions/${requisitionId}/candidate-visibility`, body).then(r => r.data as RoleVisibility),
  getCreditNotes: (invoiceId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/invoices/${invoiceId}/credit-notes`).then(r => r.data as CreditNote[]),
  issueCreditNote: (invoiceId: string, body: { amount: number; reason: string }) =>
    apiClient.post(`/api/v1/recruitment-agency/invoices/${invoiceId}/credit-notes`, body).then(r => r.data as CreditNote),
   recordPayment: (id: string, body: { amount: number; paidDate: string; method?: string; reference?: string; idempotencyKey?: string; bankAccountId?: string }) =>
    apiClient.post(`/api/v1/recruitment-agency/invoices/${id}/payments`, body).then(r => r.data as AgencyInvoice),

  // Portal invites
  getPortalAccessGrants: (clientId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${clientId}/portal-invites`).then(r => r.data as PortalAccessGrant[]),
  invitePortalUser: (clientId: string, email: string) =>
    apiClient.post(`/api/v1/recruitment-agency/clients/${clientId}/portal-invites`, { email }).then(r => r.data as PortalAccessGrant),
   revokePortalAccess: (clientId: string, grantId: string) =>
    apiClient.post(`/api/v1/recruitment-agency/clients/${clientId}/portal-invites/${grantId}/revoke`).then(r => r.data as PortalAccessGrant),

  // Agreements
  getAgreements: (clientId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/clients/${clientId}/agreements`).then(r => r.data as Agreement[]),
  createAgreement: (clientId: string, body: AgreementInput) =>
    apiClient.post(`/api/v1/recruitment-agency/clients/${clientId}/agreements`, body).then(r => r.data as Agreement),
  updateAgreement: (id: string, body: AgreementInput) =>
    apiClient.put(`/api/v1/recruitment-agency/agreements/${id}`, body).then(r => r.data as Agreement),
  activateAgreement: (id: string) =>
    apiClient.post(`/api/v1/recruitment-agency/agreements/${id}/activate`).then(r => r.data as Agreement),
  terminateAgreement: (id: string, reason: string) =>
    apiClient.post(`/api/v1/recruitment-agency/agreements/${id}/terminate`, { reason }).then(r => r.data as Agreement),

  // Candidate consent
  getConsentStatement: () =>
    apiClient.get("/api/v1/recruitment-agency/consent-statement").then(r => r.data as ConsentStatement),
  getConsents: (candidateId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/candidates/${candidateId}/consents`).then(r => r.data as Consent[]),
  recordConsent: (candidateId: string, body: { purpose: string; source: string; grantedOn: string; expiresOn?: string | null; reference?: string | null }) =>
    apiClient.post(`/api/v1/recruitment-agency/candidates/${candidateId}/consents`, body).then(r => r.data as Consent),
  withdrawConsent: (id: string, reason: string) =>
    apiClient.post(`/api/v1/recruitment-agency/consents/${id}/withdraw`, { reason }).then(r => r.data as Consent),

  // Settings
  updateSubmissionRules: (body: { requireSubmissionConsent: boolean; requireClientAgreement: boolean }) =>
    apiClient.put("/api/v1/recruitment-agency/profile/submission-rules", body).then(r => r.data),

  // Applications: candidates being considered for a role, before they are submitted to the client
  getApplications: (requisitionId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/requisitions/${requisitionId}/applications`).then(r => r.data as Application[]),
  addApplication: (requisitionId: string, candidateId: string, source?: string) =>
    apiClient.post(`/api/v1/recruitment-agency/requisitions/${requisitionId}/applications`, { candidateId, source: source || null }).then(r => r.data as Application),
  screenApplication: (id: string, score: number | null, notes: string | null) =>
    apiClient.put(`/api/v1/recruitment-agency/applications/${id}/screening`, { score, notes }).then(r => r.data as Application),
  moveApplication: (id: string, toStage: string, reason?: string) =>
    apiClient.post(`/api/v1/recruitment-agency/applications/${id}/move`, { toStage, reason: reason || null }).then(r => r.data as Application),
  submitApplication: (id: string) =>
    apiClient.post(`/api/v1/recruitment-agency/applications/${id}/submit`).then(r => r.data as Application),

  // Overview and reports (read only)
  getDashboard: () => apiClient.get("/api/v1/recruitment-agency/dashboard").then(r => r.data as AgencyDashboard),
  getPipeline: () => apiClient.get("/api/v1/recruitment-agency/pipeline").then(r => r.data as PipelineCard[]),
  getAllRoles: (status?: string) =>
    apiClient.get("/api/v1/recruitment-agency/roles", { params: status && status !== "ALL" ? { status } : {} }).then(r => r.data as RoleRow[]),
  getAllInvoices: (filter: string) =>
    apiClient.get("/api/v1/recruitment-agency/invoices", { params: { filter } }).then(r => r.data as InvoiceRow[]),
  getReportCatalogue: () => apiClient.get("/api/v1/recruitment-agency/reports").then(r => r.data as ReportInfo[]),
  getReport: (type: string, from?: string, to?: string) =>
    apiClient.get(`/api/v1/recruitment-agency/reports/${type}`, { params: { ...(from ? { from } : {}), ...(to ? { to } : {}) } }).then(r => r.data as ReportTable),

  // Refunds, replacement searches, signed agreement copies, erasure requests
  getRefunds: (invoiceId: string) => apiClient.get(`/api/v1/recruitment-agency/invoices/${invoiceId}/refunds`).then(r => r.data as Refund[]),
  recordRefund: (invoiceId: string, body: { amount: number; refundedOn: string; method: string; reference?: string; bankAccountId?: string }) =>
    apiClient.post(`/api/v1/recruitment-agency/invoices/${invoiceId}/refunds`, body).then(r => r.data as Refund),
  openReplacementSearch: (placementId: string) =>
    apiClient.post(`/api/v1/recruitment-agency/placements/${placementId}/replacement-search`).then(r => r.data as Requisition),
  uploadSignedCopy: (agreementId: string, file: File) => {
    const form = new FormData()
    form.append("file", file)
    return apiClient.post(`/api/v1/recruitment-agency/agreements/${agreementId}/signed-copy`, form,
      { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data as { fileName: string })
  },
  downloadSignedCopy: (agreementId: string) =>
    apiClient.get(`/api/v1/recruitment-agency/agreements/${agreementId}/signed-copy`, { responseType: "blob" }).then(r => r.data as Blob),
  getErasureRequests: () => apiClient.get("/api/v1/recruitment-agency/erasure-requests").then(r => r.data as ErasureRequestRow[]),
  completeErasure: (id: string, note?: string) =>
    apiClient.post(`/api/v1/recruitment-agency/erasure-requests/${id}/complete`, { note: note || null }).then(r => r.data as ErasureRequestRow),
  refuseErasure: (id: string, note: string) =>
    apiClient.post(`/api/v1/recruitment-agency/erasure-requests/${id}/refuse`, { note }).then(r => r.data as ErasureRequestRow),
}
