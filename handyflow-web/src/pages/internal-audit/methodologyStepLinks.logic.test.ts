import { describe, expect, it } from "vitest"
import { linkableSteps, stepCountText, stepsFor, stepText, type StepLinkRow, type StepOption } from "./methodologyStepLinks.logic"

const row = (itemId: string, stepId: string): StepLinkRow => ({ itemId, stepId, controlCode: "AC-1", area: "Access", status: "IN_PROGRESS", linkedBy: "A", linkedAt: "" })
const opt = (id: string, controlCode: string): StepOption => ({ id, controlCode, area: "Access", status: "NOT_STARTED" })

describe("methodology step links", () => {
  it("keeps only the rows of the requirement", () => {
    expect(stepsFor([row("i1", "s1"), row("i2", "s2")], "i1")).toHaveLength(1)
    expect(stepsFor(undefined, "i1")).toEqual([])
  })
  it("offers steps not already linked, sorted by code", () => {
    expect(linkableSteps([opt("s2", "B-2"), opt("s1", "A-1"), opt("s3", "C-3")], [row("i1", "s1")], "i1").map(s => s.controlCode)).toEqual(["B-2", "C-3"])
  })
  it("still offers a step linked to another requirement", () => {
    expect(linkableSteps([opt("s1", "A-1")], [row("i2", "s1")], "i1")).toHaveLength(1)
  })
  it("words counts and steps plainly", () => {
    expect(stepCountText(0)).toBe("No programme steps linked")
    expect(stepCountText(1)).toBe("1 programme step linked")
    expect(stepCountText(3)).toBe("3 programme steps linked")
    expect(stepText(row("i", "s"))).toBe("AC-1 Access (in progress)")
  })
})
