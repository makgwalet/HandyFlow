import { describe, it, expect } from "vitest"
import { securityAccess } from "./securityAccess"

describe("securityAccess: the ten permissions split out in V1361", () => {
  const all = {
    attendanceOverride: "SECURITY_ATTENDANCE_OVERRIDE", rosterManage: "SECURITY_ROSTER_MANAGE", incidentManage: "SECURITY_INCIDENT_MANAGE",
    incidentClose: "SECURITY_INCIDENT_CLOSE", controlRoom: "SECURITY_CONTROL_ROOM", patrolManage: "SECURITY_PATROL_MANAGE",
    siteManage: "SECURITY_SITE_MANAGE", billingManage: "SECURITY_BILLING_MANAGE", clientPortalManage: "SECURITY_CLIENT_PORTAL_MANAGE",
    armouryAdmin: "SECURITY_ARMOURY_ADMIN",
  } as const
  it("each flag follows exactly its own permission", () => {
    for (const [flag, perm] of Object.entries(all)) {
      const a = securityAccess([perm]) as unknown as Record<string, boolean>
      expect(a[flag], flag).toBe(true)
      for (const other of Object.keys(all)) if (other !== flag) expect(a[other], `${flag} should not give ${other}`).toBe(false)
    }
  })
  it("SECURITY_MANAGE and SECURITY_ADMIN no longer imply any of them", () => {
    const a = securityAccess(["SECURITY_READ", "SECURITY_MANAGE", "SECURITY_ADMIN"]) as unknown as Record<string, boolean>
    for (const flag of Object.keys(all)) expect(a[flag], flag).toBe(false)
  })
})
