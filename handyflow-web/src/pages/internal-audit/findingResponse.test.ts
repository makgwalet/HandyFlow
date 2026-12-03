import { describe, it, expect } from "vitest"
import { responseProblem, positionLabel, canRespond, POSITIONS } from "./findingResponse.logic"

describe("management response helpers", () => {
  it("accepts a short text only when the finding is accepted", () => {
    expect(responseProblem("ACCEPTED", "We will do this.")).toBeNull()
    expect(responseProblem("ACCEPTED", "ok")).not.toBeNull()
    expect(responseProblem("DISAGREED", "Not agreed.")).not.toBeNull()
    expect(responseProblem("PARTLY_ACCEPTED", "Agreed for branches, not head office.")).toBeNull()
  })
  it("caps the length", () => {
    expect(responseProblem("ACCEPTED", "x".repeat(2000))).toBeNull()
    expect(responseProblem("ACCEPTED", "x".repeat(2001))).not.toBeNull()
  })
  it("labels positions, including old responses with none", () => {
    expect(positionLabel("DISAGREED")).toBe("Disagreed")
    expect(positionLabel(null)).toBe("No position recorded")
    expect(POSITIONS.map(p => p.value)).toEqual(["ACCEPTED", "PARTLY_ACCEPTED", "DISAGREED"])
  })
  it("does not take responses on a closed finding", () => {
    expect(canRespond("CLOSED")).toBe(false)
    expect(canRespond("IN_PROGRESS")).toBe(true)
  })
})
