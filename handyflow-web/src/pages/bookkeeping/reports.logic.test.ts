import { describe, it, expect } from "vitest"
import { defaultRange, draftsNote, rangeProblem, resultWord } from "./reports.logic"

describe("reports logic", () => {
  it("runs from 1 January to today by default", () => {
    expect(defaultRange(new Date(2026, 11, 9))).toEqual(["2026-01-01", "2026-12-09"])
    expect(defaultRange(new Date(2026, 0, 5))).toEqual(["2026-01-01", "2026-01-05"])
  })
  it("needs both dates in order", () => {
    expect(rangeProblem("", "2026-12-09")).not.toBeNull()
    expect(rangeProblem("2026-12-09", "2026-01-01")).toMatch(/cannot end before/)
    expect(rangeProblem("2026-01-01", "2026-01-01")).toBeNull()
  })
  it("words a profit and a loss", () => { expect(resultWord(5)).toBe("Net profit"); expect(resultWord(-5)).toBe("Net loss"); expect(resultWord(0)).toBe("Net profit") })
  it("says when drafts are left out", () => {
    expect(draftsNote(0)).toBeNull()
    expect(draftsNote(1)).toBe("1 draft journal is not in these figures. Only posted journals count.")
    expect(draftsNote(3)).toMatch(/3 draft journals are not in these figures/)
  })
})
