// What the signed-in user may do in the Security module, from their permission list. Mirrors the server (V845/V846):
// the server is what enforces it; this only keeps the UI from offering buttons that would answer 403.

export interface SecurityAccess {
  payrollRead: boolean
  payrollManage: boolean
  payrollApprove: boolean
  payrollPay: boolean
  armouryIssue: boolean
  screeningDecide: boolean
  bankingManage: boolean
  integrationsManage: boolean
  // V1361 split (what SECURITY_MANAGE and SECURITY_ADMIN used to cover)
  attendanceOverride: boolean
  rosterManage: boolean
  incidentManage: boolean
  incidentClose: boolean
  controlRoom: boolean
  patrolManage: boolean
  siteManage: boolean
  billingManage: boolean
  clientPortalManage: boolean
  armouryAdmin: boolean
  /** SECURITY_ADMIN, which may still revoke an API key. */
  securityAdmin: boolean
}

export function securityAccess(permissions: readonly string[] | null | undefined): SecurityAccess {
  const has = (p: string) => !!permissions && permissions.includes(p)
  return {
    payrollRead: has("SECURITY_PAYROLL_READ"),
    payrollManage: has("SECURITY_PAYROLL_MANAGE"),
    payrollApprove: has("SECURITY_PAYROLL_APPROVE"),
    payrollPay: has("SECURITY_PAYROLL_PAY"),
    armouryIssue: has("SECURITY_ARMOURY_ISSUE"),
    screeningDecide: has("SECURITY_SCREENING_DECIDE"),
    bankingManage: has("SECURITY_GUARD_BANKING_MANAGE"),
    integrationsManage: has("SECURITY_INTEGRATIONS_MANAGE"),
    attendanceOverride: has("SECURITY_ATTENDANCE_OVERRIDE"),
    rosterManage: has("SECURITY_ROSTER_MANAGE"),
    incidentManage: has("SECURITY_INCIDENT_MANAGE"),
    incidentClose: has("SECURITY_INCIDENT_CLOSE"),
    controlRoom: has("SECURITY_CONTROL_ROOM"),
    patrolManage: has("SECURITY_PATROL_MANAGE"),
    siteManage: has("SECURITY_SITE_MANAGE"),
    billingManage: has("SECURITY_BILLING_MANAGE"),
    clientPortalManage: has("SECURITY_CLIENT_PORTAL_MANAGE"),
    armouryAdmin: has("SECURITY_ARMOURY_ADMIN"),
    securityAdmin: has("SECURITY_ADMIN"),
  }
}
