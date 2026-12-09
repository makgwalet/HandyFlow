import { describe, it, expect } from "vitest"
import { DEFAULT_SETTINGS, daysLeftLabel, eventProblem, settingsProblem } from "./prescription.logic"

describe("prescription logic", () => {
  it("is off by default and valid", () => {
    expect(DEFAULT_SETTINGS.enabled).toBe(false)
    expect(settingsProblem(DEFAULT_SETTINGS)).toBeNull()
  })
  it("needs a source before it is switched on", () => {
    expect(settingsProblem({ ...DEFAULT_SETTINGS, enabled: true })).toMatch(/where the period comes from/)
    expect(settingsProblem({ ...DEFAULT_SETTINGS, enabled: true, sourceNote: "Counsel, Dec 2026" })).toBeNull()
  })
  it("rejects silly years and warning days", () => {
    expect(settingsProblem({ ...DEFAULT_SETTINGS, years: 0 })).toMatch(/years/)
    expect(settingsProblem({ ...DEFAULT_SETTINGS, years: 31 })).toMatch(/years/)
    expect(settingsProblem({ ...DEFAULT_SETTINGS, years: NaN })).toMatch(/years/)
    expect(settingsProblem({ ...DEFAULT_SETTINGS, warnDays: -1 })).toMatch(/warning/)
  })
  it("needs a past date and a note for an interruption", () => {
    expect(eventProblem("", "x", "2026-12-09")).toMatch(/date/)
    expect(eventProblem("2026-12-10", "x", "2026-12-09")).toMatch(/future/)
    expect(eventProblem("2026-12-09", " ", "2026-12-09")).toMatch(/what happened/)
    expect(eventProblem("2026-12-09", "Acknowledged in writing", "2026-12-09")).toBeNull()
  })
  it("describes the time left in plain words", () => {
    expect(daysLeftLabel(null)).toMatch(/No date/)
    expect(daysLeftLabel(-1)).toBe("Passed 1 day ago")
    expect(daysLeftLabel(-10)).toBe("Passed 10 days ago")
    expect(daysLeftLabel(0)).toBe("Last day")
    expect(daysLeftLabel(1)).toBe("1 day left")
    expect(daysLeftLabel(37)).toBe("37 days left")
  })
})
