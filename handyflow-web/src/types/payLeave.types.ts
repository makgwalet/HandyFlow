export type LeaveStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "CANCELLED"

export interface LeaveType { id: string; code: string; name: string; daysPerYear: number; paid: boolean }

export interface LeaveBalance {
  employeeId: string; employeeName: string; leaveTypeId: string; leaveTypeName: string
  accrued: number; adjustments: number; taken: number; pending: number; balance: number
}

export interface LeaveRequest {
  id: string; clientId: string; clientName: string; employeeId: string; employeeName: string; leaveTypeId: string; leaveTypeName: string
  startDate: string; endDate: string; days: number; status: LeaveStatus; source: "BUREAU" | "PORTAL" | "EMPLOYEE"; note?: string | null; overBalance: boolean
  requestedByName?: string | null; requestedAt: string; decidedByName?: string | null; decidedAt?: string | null; decisionNote?: string | null
}

export interface LeaveEmployee { id: string; name: string }

export interface ClientLeave { employees: LeaveEmployee[]; types: LeaveType[]; balances: LeaveBalance[]; requests: LeaveRequest[] }

export interface CreateLeaveRequest { employeeId: string; leaveTypeId: string; startDate: string; endDate: string; note?: string }
export interface SaveLeaveType { code: string; name: string; daysPerYear: number; paid: boolean }
export interface AdjustLeave { employeeId: string; leaveTypeId: string; days: number; reason: string; effectiveOn?: string }
