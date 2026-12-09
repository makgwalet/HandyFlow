import { describe, it, expect } from "vitest"
import { DEFAULT_RULE, ruleProblem, ruleSummary, hourLabel, timeLabel } from "./contacthours.logic"

describe("contact hours logic", () => {
  it("accepts the defaults", () => expect(ruleProblem(DEFAULT_RULE)).toBeNull())
  it("rejects hours that are out of range or back to front", () => {
    expect(ruleProblem({ ...DEFAULT_RULE, earliestHour: 24 })).toMatch(/earliest hour/)
    expect(ruleProblem({ ...DEFAULT_RULE, latestHour: 0 })).toMatch(/latest hour/)
    expect(ruleProblem({ ...DEFAULT_RULE, earliestHour: 21, latestHour: 6 })).toMatch(/before the latest/)
    expect(ruleProblem({ ...DEFAULT_RULE, earliestHour: NaN })).toMatch(/earliest hour/)
  })
  it("needs a source before the rule is switched on", () => {
    expect(ruleProblem({ ...DEFAULT_RULE, enabled: true })).toMatch(/where these hours come from/)
    expect(ruleProblem({ ...DEFAULT_RULE, enabled: true, sourceNote: "Council FAQ" })).toBeNull()
  })
  it("summarises the rule in plain words", () => {
    expect(ruleSummary(DEFAULT_RULE)).toMatch(/rule is off/)
    expect(ruleSummary({ ...DEFAULT_RULE, enabled: true, latestHour: 24, sourceNote: "x" })).toMatch(/06:00 to midnight.*No contact on Sundays/)
    expect(hourLabel(9)).toBe("09:00")
    expect(timeLabel("08:30:00")).toBe("08:30")
    expect(timeLabel(null)).toBe("")
  })
})
