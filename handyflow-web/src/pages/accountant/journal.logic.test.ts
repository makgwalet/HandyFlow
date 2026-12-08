import { describe, it, expect } from "vitest"
import { canReverse, reverseProblem } from "./journal.logic"

describe("journal reversal", () => {
  const posted = { status: "POSTED", journalDate: "2026-11-10" }
  it("only a posted journal that was not reversed and is not itself a reversal", () => {
    expect(canReverse(posted)).toBe(true)
    expect(canReverse({ status: "PREPARED" })).toBe(false)
    expect(canReverse({ ...posted, reversedByJournalId: "x" })).toBe(false)
    expect(canReverse({ ...posted, reversesJournalId: "x" })).toBe(false)
  })
  it("needs a date not before the journal and a reason", () => {
    expect(reverseProblem(posted, "2026-11-09", "Wrong account")).toMatch(/before 2026-11-10/)
    expect(reverseProblem(posted, "", "Wrong account")).toMatch(/date/)
    expect(reverseProblem(posted, "2026-12-01", "  oo ")).toMatch(/why/)
    expect(reverseProblem(posted, "2026-12-01", "Wrong account")).toBeNull()
  })
})
