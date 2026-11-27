export type AccessStatus = "NONE" | "INVITED" | "ACTIVE" | "REVOKED" | "LOCKED"

export interface AccessRow {
  employeeId: string; employeeName: string; employeeNumber?: string | null; email?: string | null; hasIdNumber: boolean
  accessId?: string | null; status: AccessStatus; invitedAt?: string | null; acceptedAt?: string | null; inviteExpiresAt?: string | null
}
export interface CertificateRelease { period: string; taxYear: number; releasedAt: string; releasedByName?: string | null }
export interface ReleaseRequest { period: string; taxYear: number }

export interface RegisterEmployee { inviteToken: string; idLast4: string; password: string }
export interface RegisterEmployeeResponse { token: string; portalUserId: string; email: string; fullName: string; accessId: string }

export interface MyAccess { accessId: string; employeeName: string; employerName: string }
export interface MyPayslip {
  payslipId: string; runId: string; runNumber: string; periodStart: string; periodEnd: string; payDate: string
  earnings: number; deductions: number; net: number
}
export interface MyCertificate { period: string; taxYear: number; type: string; releasedAt: string }
export interface MyBank { bankName?: string | null; accountMasked?: string | null; branchCode?: string | null; changePending: boolean; changeRequestedAt?: string | null }
export interface BankChangeRequest { bankName: string; accountNumber: string; branchCode: string }
export interface LeaveAsk { leaveTypeId: string; startDate: string; endDate: string; note?: string }
