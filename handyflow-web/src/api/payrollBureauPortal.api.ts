// src/api/payrollBureauPortal.api.ts
import { payrollBureauPortalApiClient as apiClient} from "./payrollBureauPortal.client"
import type { ClientLeave, LeaveRequest, CreateLeaveRequest } from "../types/payLeave.types"
import type { InputPeriod, InputPeriodDetail, InputOptions, AddInputLine } from "../types/payInputs.types"
import type { MyAccess, MyPayslip, MyCertificate, MyBank, BankChangeRequest, LeaveAsk, RegisterEmployee, RegisterEmployeeResponse } from "../types/payEmployeeAccess.types"
import type { PortalClientSummary, PortalFeeNote, PortalDeadline, PortalPayRun, PortalPayRunDetail } from "../types/payrollBureauPortal.types"

interface PortalAuthResponse { token: string; portalUserId: string; email: string; fullName: string }

// ENDPOINT PATH CAVEAT: /clients, /fee-notes, /deadlines below follow
// the exact naming convention already confirmed working for BOTH
// recruitmentagency and bookingagency's portals this session (verified
// via Swagger for recruitmentagency specifically) — but I don't have
// direct confirmation these exact paths exist for payrollbureau's
// portal specifically, only that its portal controller exists per the
// discovery doc's own Section 53-54 summary. If these 404, check the
// real PayrollBureauPortalDataController for the actual path names.
export const payrollBureauPortalApi = {
  login: (body: { email: string; password: string }) =>
    apiClient.post("/api/v1/payroll-bureau/portal/auth/login", body).then(res => res.data as PortalAuthResponse),
  
  register: (body: { inviteToken: string; password: string; fullName: string }) =>
    apiClient.post("/api/v1/payroll-bureau/portal/auth/register", body).then(res => res.data as PortalAuthResponse),
  
  getMyClients: () =>
    apiClient.get("/api/v1/payroll-bureau/portal/clients").then(res => res.data as PortalClientSummary[]),
  
  getMyFeeNotes: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/fee-notes`).then(res => (res.data as { content: PortalFeeNote[] }).content),
  
  getMyDeadlines: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/deadlines`).then(res => res.data as PortalDeadline[]),

  getMyLeave: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/leave`).then(res => res.data as ClientLeave),
  requestLeave: (clientId: string, body: CreateLeaveRequest) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/leave/requests`, body).then(res => res.data as LeaveRequest),
  withdrawLeave: (clientId: string, id: string) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/leave/requests/${id}/withdraw`).then(res => res.data as LeaveRequest),

  getMyPayRuns: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/pay-runs`).then(res => res.data as PortalPayRun[]),
  getMyPayRun: (clientId: string, runId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/pay-runs/${runId}`).then(res => res.data as PortalPayRunDetail),
  downloadPayslip: (clientId: string, runId: string, payslipId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/pay-runs/${runId}/payslips/${payslipId}/pdf`, { responseType: "blob" }).then(res => res.data as Blob),
  approvePayRun: (clientId: string, runId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/pay-runs/${runId}/approve`).then(res => res.data as PortalPayRun),
  declinePayRun: (clientId: string, runId: string, reason: string) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/pay-runs/${runId}/decline`, { reason }).then(res => res.data as PortalPayRun),

  getInputPeriods: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods`).then(res => res.data as InputPeriod[]),
  getInputOptions: (clientId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-options`).then(res => res.data as InputOptions),
  getInputPeriod: (clientId: string, periodId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods/${periodId}`).then(res => res.data as InputPeriodDetail),
  addInputLine: (clientId: string, periodId: string, body: AddInputLine) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods/${periodId}/lines`, body).then(res => res.data as InputPeriodDetail),
  removeInputLine: (clientId: string, periodId: string, lineId: string) =>
    apiClient.delete(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods/${periodId}/lines/${lineId}`).then(res => res.data as InputPeriodDetail),
  setInputNotes: (clientId: string, periodId: string, notes: string) =>
    apiClient.put(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods/${periodId}/notes`, { notes }).then(res => res.data as InputPeriodDetail),
  submitInputs: (clientId: string, periodId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods/${periodId}/submit`).then(res => res.data as InputPeriodDetail),
  reopenInputs: (clientId: string, periodId: string) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/clients/${clientId}/input-periods/${periodId}/reopen`).then(res => res.data as InputPeriodDetail),

  // ---- an employee's own self-service ----
  registerEmployee: (body: RegisterEmployee) =>
    apiClient.post("/api/v1/payroll-bureau/portal/auth/employee-register", body).then(res => res.data as RegisterEmployeeResponse),
  getMyAccesses: () =>
    apiClient.get("/api/v1/payroll-bureau/portal/me").then(res => res.data as MyAccess[]),
  linkEmployeeInvite: (body: { inviteToken: string; idLast4: string }) =>
    apiClient.post("/api/v1/payroll-bureau/portal/me/link", body).then(res => res.data as MyAccess),
  getMyPayslips: (accessId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/me/${accessId}/payslips`).then(res => res.data as MyPayslip[]),
  downloadMyPayslip: (accessId: string, payslipId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/me/${accessId}/payslips/${payslipId}/pdf`, { responseType: "blob" }).then(res => res.data as Blob),
  getMyCertificates: (accessId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/me/${accessId}/certificates`).then(res => res.data as MyCertificate[]),
  downloadMyCertificate: (accessId: string, period: string, taxYear: number) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/me/${accessId}/certificates/pdf`, { params: { period, taxYear }, responseType: "blob" }).then(res => res.data as Blob),
  getMyOwnLeave: (accessId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/me/${accessId}/leave`).then(res => res.data as ClientLeave),
  askMyLeave: (accessId: string, body: LeaveAsk) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/me/${accessId}/leave/requests`, body).then(res => res.data as LeaveRequest),
  withdrawMyLeave: (accessId: string, id: string) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/me/${accessId}/leave/requests/${id}/withdraw`).then(res => res.data as LeaveRequest),
  getMyBank: (accessId: string) =>
    apiClient.get(`/api/v1/payroll-bureau/portal/me/${accessId}/bank`).then(res => res.data as MyBank),
  askMyBankChange: (accessId: string, body: BankChangeRequest) =>
    apiClient.post(`/api/v1/payroll-bureau/portal/me/${accessId}/bank`, body).then(res => res.data as MyBank),
}
