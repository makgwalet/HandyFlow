import { usePermission } from "../../hooks/usePermission"
import type { SecurityAccess } from "./securityAccess"

/** The signed-in user's access to the split-out Security actions (see securityAccess.ts). */
export function useSecurityAccess(): SecurityAccess {
  return {
    payrollRead: usePermission("SECURITY_PAYROLL_READ"),
    payrollManage: usePermission("SECURITY_PAYROLL_MANAGE"),
    payrollApprove: usePermission("SECURITY_PAYROLL_APPROVE"),
    payrollPay: usePermission("SECURITY_PAYROLL_PAY"),
    armouryIssue: usePermission("SECURITY_ARMOURY_ISSUE"),
    screeningDecide: usePermission("SECURITY_SCREENING_DECIDE"),
    bankingManage: usePermission("SECURITY_GUARD_BANKING_MANAGE"),
    integrationsManage: usePermission("SECURITY_INTEGRATIONS_MANAGE"),
    attendanceOverride: usePermission("SECURITY_ATTENDANCE_OVERRIDE"),
    rosterManage: usePermission("SECURITY_ROSTER_MANAGE"),
    incidentManage: usePermission("SECURITY_INCIDENT_MANAGE"),
    incidentClose: usePermission("SECURITY_INCIDENT_CLOSE"),
    controlRoom: usePermission("SECURITY_CONTROL_ROOM"),
    patrolManage: usePermission("SECURITY_PATROL_MANAGE"),
    siteManage: usePermission("SECURITY_SITE_MANAGE"),
    billingManage: usePermission("SECURITY_BILLING_MANAGE"),
    clientPortalManage: usePermission("SECURITY_CLIENT_PORTAL_MANAGE"),
    armouryAdmin: usePermission("SECURITY_ARMOURY_ADMIN"),
    securityAdmin: usePermission("SECURITY_ADMIN"),
  }
}

/** SECURITY_MANAGE itself: the coarse permission that still guards cameras, screening records, complaints and device policy. Kept apart from
 *  SecurityAccess on purpose, which lists only what was split out of it. */
export function useSecurityManage(): boolean {
  return usePermission("SECURITY_MANAGE")
}
