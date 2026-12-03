import { describe, it, expect } from "vitest"
import { reasonRequired, reasonProblem, canRemoveEntry, isClosed, changeLabel, entryChangeBody } from "./planChange.logic"

describe("plan change helpers", () => {
  it("needs a reason once the plan is not a draft", () => {
    expect(reasonRequired("DRAFT")).toBe(false)
    expect(reasonRequired("APPROVED")).toBe(true)
    expect(reasonRequired("ACTIVE")).toBe(true)
  })
  it("checks the reason length like the server", () => {
    expect(reasonProblem("DRAFT", "")).toBeNull()
    expect(reasonProblem("APPROVED", "")).not.toBeNull()
    expect(reasonProblem("APPROVED", "too short")).not.toBeNull()
    expect(reasonProblem("APPROVED", "x".repeat(301))).not.toBeNull()
    expect(reasonProblem("APPROVED", "  Board asked for it earlier  ")).toBeNull()
  })
  it("only lets a draft lose entries, and a closed plan nothing", () => {
    expect(canRemoveEntry("DRAFT")).toBe(true)
    expect(canRemoveEntry("APPROVED")).toBe(false)
    expect(isClosed("CLOSED")).toBe(true)
    expect(isClosed("ACTIVE")).toBe(false)
  })
  it("labels change types and falls back to the raw type", () => {
    expect(changeLabel("PLAN_APPROVED")).toBe("Plan approved")
    expect(changeLabel("SOMETHING_NEW")).toBe("SOMETHING_NEW")
  })
  it("builds the change body with blanks as null", () => {
    expect(entryChangeBody({ plannedQuarter: "3", rationale: "  ", status: "DEFERRED", reason: " Capacity " }))
      .toEqual({ plannedQuarter: 3, rationale: null, status: "DEFERRED", reason: "Capacity" })
    expect(entryChangeBody({ plannedQuarter: "", rationale: "r", status: "PLANNED", reason: "" }).plannedQuarter).toBeNull()
  })
})
