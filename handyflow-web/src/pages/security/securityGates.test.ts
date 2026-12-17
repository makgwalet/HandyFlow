import { describe, it, expect } from "vitest"
import { readFileSync } from "node:fs"
import { join } from "node:path"

// These screens call routes the server guards with the V1361 split permissions. Each button that does so must be wrapped in
// <SecOnly when={access.<flag>}>, with the flag that matches the server. Reads the source, because a missed button compiles fine
// and only shows up as a 403 for someone who was never meant to press it.
const EXPECTED: Record<string, Record<string, number>> = {
  "IncidentsTab.tsx": { incidentManage: 2, incidentClose: 1 },
  "ControlRoomTab.tsx": { controlRoom: 5 },
  "RotationPatternsTab.tsx": { rosterManage: 6 },
  "PatrolRoutesTab.tsx": { patrolManage: 2 },
  "SitesTab.tsx": { siteManage: 4, clientPortalManage: 1, securityAdmin: 1 },
  // 0802: the screens whose routes ask for the permissions below
  "BranchesTab.tsx": { siteManage: 3 },
  "RegionsPanel.tsx": { siteManage: 3 },
  "PostOrdersTab.tsx": { siteManage: 4 },
  "DeviceSessionsTab.tsx": { attendanceOverride: 1 },
  "SiteAccessOverviewTab.tsx": { securityAdmin: 1 },
}
// Cameras, screening records and the device policy still ask for SECURITY_MANAGE itself.
const MANAGE: Record<string, number> = { "CctvTab.tsx": 4, "GuardScreeningTab.tsx": 2, "DeviceCompliancePanel.tsx": 1 }

const count = (src: string, flag: string) => (src.match(new RegExp(`<SecOnly when=\\{access\\.${flag}\\}>`, "g")) ?? []).length

describe("security screens gate their buttons by the split permissions", () => {
  for (const [file, flags] of Object.entries(EXPECTED)) {
    it(`${file}`, () => {
      const src = readFileSync(join(__dirname, file), "utf8")
      expect(src).toContain("useSecurityAccess()")
      for (const [flag, n] of Object.entries(flags)) expect({ file, flag, n: count(src, flag) }).toEqual({ file, flag, n })
      // nothing else is wrapped: a new gate must be added here on purpose
      const total = (src.match(/<SecOnly when=/g) ?? []).length
      expect({ file, total }).toEqual({ file, total: Object.values(flags).reduce((a, b) => a + b, 0) })
    })
  }
  for (const [file, n] of Object.entries(MANAGE)) {
    it(`${file} (SECURITY_MANAGE)`, () => {
      const src = readFileSync(join(__dirname, file), "utf8")
      expect(src).toContain("useSecurityManage()")
      expect({ file, n: (src.match(/<SecOnly when=\{securityManage\}>/g) ?? []).length }).toEqual({ file, n })
      expect({ file, total: (src.match(/<SecOnly when=/g) ?? []).length }).toEqual({ file, total: n })
    })
  }
  it("the site branch and signed-QR controls are switched off, not hidden, without SECURITY_SITE_MANAGE", () => {
    const src = readFileSync(join(__dirname, "SitesTab.tsx"), "utf8")
    expect(src).toContain("disabled={setSiteBranch.isPending || !access.siteManage}")
    expect(src).toContain("disabled={setQrEnforcement.isPending || !access.siteManage}")
  })
  it("the incident PDF button calls the imported download, not itself (0803)", () => {
    const src = readFileSync(join(__dirname, "IncidentsTab.tsx"), "utf8")
    expect(src).not.toMatch(/const downloadPdf\s*=/)
    expect(src).toMatch(/await downloadPdf\(/)
    expect(src).toMatch(/pdfMutation\.mutate\(inc\.id\)/)
  })
})
