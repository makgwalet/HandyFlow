import { describe, expect, it } from "vitest"
import { gateState, labelOf, nextStep, noteProblem, resultText } from "./documentMigration.logic"

describe("nextStep", () => {
  it("starts with discovery when nothing is known", () => { expect(nextStep({}).step).toBe("discover") })
  it("copies before checking, checks before cutting over", () => {
    expect(nextStep({ PENDING: 2, COPIED: 1, VERIFIED: 1 }).step).toBe("copy")
    expect(nextStep({ COPIED: 1, VERIFIED: 1 }).step).toBe("verify")
    expect(nextStep({ VERIFIED: 1, CUTOVER: 5 }).step).toBe("cutover")
  })
  it("points at the list when only problems are left", () => {
    const n = nextStep({ CUTOVER: 5, FAILED: 1, MANUAL_REVIEW_REQUIRED: 2 })
    expect(n.step).toBeNull()
    expect(n.text).toContain("3 file(s)")
  })
  it("says it is finished when everything is served or left out", () => {
    expect(nextStep({ CUTOVER: 4, EXCLUDED: 1 }).text).toContain("Every file")
  })
})

describe("resultText", () => {
  it("describes each batch in one line", () => {
    expect(resultText("copy", { attempted: 5, copied: 3, heldForReview: 1, failed: 1, blocked: 0 })).toContain("3 copied")
    expect(resultText("cutover", { cutOver: 2, heldBack: 1 })).toBe("2 cut over, 1 held back (see the list for why).")
    expect(resultText("discover", { discovered: 10, pending: 8, needsReview: 2, more: true })).toContain("run it again")
    expect(resultText("rollback", { rolledBack: 4 })).toContain("4 file(s)")
  })
})

describe("gateState", () => {
  const now = new Date("2026-12-09T08:00:00Z")
  it("tells missing, current and stale apart", () => {
    expect(gateState(undefined, now)).toBe("missing")
    expect(gateState("2026-12-01T08:00:00Z", now)).toBe("current")
    expect(gateState("2026-11-20T08:00:00Z", now)).toBe("stale")
  })
})

describe("misc", () => {
  it("labels unknown statuses as they are", () => { expect(labelOf("CUTOVER")).toBe("Served from Documents"); expect(labelOf("X")).toBe("X") })
  it("needs a note", () => { expect(noteProblem("  ")).not.toBeNull(); expect(noteProblem("Restore test 8 Dec")).toBeNull() })
})
