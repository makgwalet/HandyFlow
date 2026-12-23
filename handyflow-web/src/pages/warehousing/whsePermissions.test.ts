import { describe, it, expect } from "vitest"
import { readFileSync } from "node:fs"
import { WHSE_ADJUST, WHSE_ALERTS, WHSE_BILLING_PREPARE, WHSE_FLOOR_MAP, WHSE_LOCATIONS, WHSE_REPLENISHMENT, WHSE_INTEGRATIONS, WHSE_SETUP_SECTION, WHSE_TARIFF_EDIT, WHSE_TASK_DO, WHSE_WORK } from "./whsePermissions"

const src = (rel: string) => readFileSync(new URL(rel, import.meta.url), "utf8")

describe("warehouse screen rights", () => {
  it("every list keeps the old rights, so nobody loses a button", () => {
    for (const r of ["WAREHOUSING_MANAGE", "WAREHOUSING_ADMIN"]) {
      expect(WHSE_WORK).toContain(r)
      expect(WHSE_TASK_DO).toContain(r)
    }
    expect(WHSE_TARIFF_EDIT).toContain("WAREHOUSING_ADMIN")
    expect(WHSE_SETUP_SECTION).toContain("WAREHOUSING_ADMIN")
  })

  it("the new rights open exactly what the server lets them do", () => {
    expect(WHSE_TASK_DO).toContain("WAREHOUSING_PICK_PACK")
    expect(WHSE_WORK).not.toContain("WAREHOUSING_PICK_PACK")
    expect(WHSE_TARIFF_EDIT).toContain("WAREHOUSING_TARIFF_MANAGE")
    expect(WHSE_SETUP_SECTION).toContain("WAREHOUSING_CONFIG")
    expect(WHSE_SETUP_SECTION).toContain("WAREHOUSING_TARIFF_MANAGE")
  })

  it("making up missed days follows the server: ADMIN and BILLING_PREPARE, not MANAGE", () => {
    expect(WHSE_BILLING_PREPARE).toEqual(["WAREHOUSING_ADMIN", "WAREHOUSING_BILLING_PREPARE"])
  })

  it("approval rights never open an editing list", () => {
    for (const list of [WHSE_WORK, WHSE_TASK_DO, WHSE_TARIFF_EDIT, WHSE_SETUP_SECTION])
      for (const r of list) expect(r.endsWith("_APPROVE")).toBe(false)
  })

  it("the task tab lets a picker work a task but keeps cancel, short-resolve and sync for managers", () => {
    const t = src("./WhseTasksTab.tsx")
    expect(t).toContain("usePermissions(WHSE_TASK_DO)")
    expect(t).toContain("usePermissions(WHSE_WORK)")
    expect(t).toContain('{canDo && !finished && task.status !== "SHORT" && (')
    expect(t).toContain('{canWork && !finished && <button onClick={() => setCancelling(true)}')
    expect(t).toContain('{canWork && task.status === "SHORT" && task.taskType === "PICK" && (')
  })

  it("the Setup section opens for the configuration and tariff rights", () => {
    const n = src("../../navigation/moduleSections.ts")
    const line = n.split("\n").find(l => l.includes("id: 'setup'") && l.includes("WAREHOUSING_"))
    expect(line).toBeTruthy()
    for (const r of WHSE_SETUP_SECTION) expect(line).toContain(r)
  })

  it("adjusting follows the server: ADJUST next to MANAGE and ADMIN, never the approval right", () => {
    expect(WHSE_ADJUST).toEqual(["WAREHOUSING_ADJUST", "WAREHOUSING_MANAGE", "WAREHOUSING_ADMIN"])
    for (const r of WHSE_ADJUST) expect(r.endsWith("_APPROVE")).toBe(false)
  })

  it("the adjust button shows only to people the server lets adjust", () => {
    const t = src("./WhseInventoryTab.tsx")
    expect(t).toContain("usePermissions(WHSE_ADJUST)")
    expect(t).toContain("{canAdjust ? <button onClick={() => setAdjusting(inv)}")
  })

  it("the Webhooks section opens for ADMIN and for INTEGRATIONS", () => {
    expect(WHSE_INTEGRATIONS).toEqual(["WAREHOUSING_ADMIN", "WAREHOUSING_INTEGRATIONS"])
    const n = src("../../navigation/moduleSections.ts")
    const line = n.split("\n").find(l => l.includes("id: 'webhooks'") && l.includes("WAREHOUSING_"))
    expect(line).toBeTruthy()
    for (const r of WHSE_INTEGRATIONS) expect(line).toContain(r)
    expect(line).not.toContain("WAREHOUSING_MANAGE")
  })

  it("slice 4: each new right opens only its own area and the old rights stay", () => {
    const lists: [string[], string][] = [[WHSE_LOCATIONS, "WAREHOUSING_LOCATIONS"], [WHSE_FLOOR_MAP, "WAREHOUSING_FLOOR_MAP"], [WHSE_REPLENISHMENT, "WAREHOUSING_REPLENISHMENT"], [WHSE_ALERTS, "WAREHOUSING_ALERTS"]]
    for (const [list, own] of lists) {
      expect(list).toContain(own)
      expect(list).toContain("WAREHOUSING_MANAGE"); expect(list).toContain("WAREHOUSING_ADMIN")
      expect(list).not.toContain("WAREHOUSING_READ")
      for (const [, other] of lists) if (other !== own) expect(list).not.toContain(other)
    }
  })
})
