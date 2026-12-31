// src/api/employeePortal.api.ts — the HR employee portal: a person's own payslips, leave and tax certificates. The server checks every address against the person's own access.
import { portalClient, portalSave } from './portalClient'

const client = portalClient('employee')
const P = '/api/v1/hr/portal/employees'

export interface Employment { employeeId: string; company: string; fullName: string; employeeNumber: string; jobTitle: string | null }
export interface Payslip { id: string; payRunNumber: string; totalEarnings: number; totalDeductions: number; netPay: number; taxYear: number }
export interface TaxCertificate { id: string; taxYear: number; certificateNumber: string; certificateType: string; periodFrom: string; periodTo: string }
export interface LeaveBalance { id: string; leaveType: string; entitledDays: number; takenDays: number; pendingDays: number; availableDays: number }
export interface LeaveRequest { id: string; leaveType: string; startDate: string; endDate: string; daysRequested: number; reason: string | null; status: string; rejectionReason: string | null }
export interface NewLeave { leaveType: string; startDate: string; endDate: string; reason: string | null; halfDay: boolean; medicalCertificate: boolean }

const list = async <T,>(path: string, params?: object): Promise<T[]> => {
  const d = (await client.get(path, { params })).data
  return Array.isArray(d) ? d : d?.content ?? []
}

export const employeePortalApi = {
  employments: () => list<Employment>(P),
  payslips: (e: string) => list<Payslip>(`${P}/${e}/payslips`),
  payslipPdf: (e: string, p: Payslip) => portalSave(client, `${P}/${e}/payslips/${p.id}/pdf`, `Payslip ${p.payRunNumber}.pdf`),
  certificates: (e: string) => list<TaxCertificate>(`${P}/${e}/tax-certificates`),
  certificatePdf: (e: string, c: TaxCertificate) => portalSave(client, `${P}/${e}/tax-certificates/${c.id}/pdf`, `${c.certificateType} ${c.taxYear}.pdf`),
  balances: (e: string) => list<LeaveBalance>(`${P}/${e}/leave-balances`),
  requests: (e: string) => list<LeaveRequest>(`${P}/${e}/leave-requests`, { size: 50 }),
  ask: (e: string, body: NewLeave) => client.post(`${P}/${e}/leave-requests`, body),
}
