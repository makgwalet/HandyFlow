import { describe, expect, it } from "vitest"
import { labelOf, nextSteps, ONBOARDING_STATUS, readinessNote } from "./onboarding.logic"

describe("what can be done next with an item", () => {
  const labels = (s: string, admin: boolean) => nextSteps(s, admin).map(n => n.label)
  it("asks for evidence when receiving", () => expect(nextSteps("REQUESTED", false)[0]).toEqual({ to: "RECEIVED", label: "Mark received", needs: "evidence" }))
  it("lets only admins verify", () => {
    expect(labels("RECEIVED", true)).toContain("Verify")
    expect(labels("RECEIVED", false)).not.toContain("Verify")
  })
  it("lets only admins take a verification back", () => {
    expect(labels("VERIFIED", true)).toEqual(["Take back"])
    expect(labels("VERIFIED", false)).toEqual([])
  })
  it("asks for a reason when waiving", () => expect(nextSteps("REQUESTED", false).find(n => n.to === "WAIVED")?.needs).toBe("reason"))
  it("lets a waived item be asked for again", () => expect(labels("WAIVED", false)).toEqual(["Ask for it again"]))
})

describe("readiness wording", () => {
  it("says onboarding has not started", () => expect(readinessNote("NOT_STARTED", 0)).toContain("not been started"))
  it("counts what is missing and says it does not block policies", () => {
    expect(readinessNote("IN_PROGRESS", 1)).toBe("1 required item is not yet verified or waived. This does not stop policies being written.")
    expect(readinessNote("IN_PROGRESS", 3)).toContain("3 required items are not yet")
  })
  it("says an admin can approve when nothing is missing", () => expect(readinessNote("IN_PROGRESS", 0)).toContain("An admin can approve"))
  it("says an approved checklist never held policies back", () => expect(readinessNote("APPROVED", 0)).toBe("Approved. Policies were never held back by this checklist."))
  it("labels statuses", () => expect(labelOf(ONBOARDING_STATUS, "ON_HOLD")).toBe("On hold"))
})
