import { describe, expect, it } from "vitest"
import { branchLabel, passesBranchFilter } from "./branches.logic"

describe("branches.logic", () => {
  it("labels with the code when there is one", () => {
    expect(branchLabel({ name: "Johannesburg", code: "JHB" })).toBe("Johannesburg (JHB)")
    expect(branchLabel({ name: "Durban", code: null })).toBe("Durban")
  })
  it("filters", () => {
    expect(passesBranchFilter("", undefined)).toBe(true)
    expect(passesBranchFilter("none", undefined)).toBe(true)
    expect(passesBranchFilter("none", "b1")).toBe(false)
    expect(passesBranchFilter("b1", "b1")).toBe(true)
    expect(passesBranchFilter("b1", "b2")).toBe(false)
    expect(passesBranchFilter("b1", undefined)).toBe(false)
  })
})
