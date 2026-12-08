import { describe, it, expect } from "vitest"
import { formProblem, rulesOffText, sameAsSaved, toForm, toggleRule, toRequest, type SettingsView } from "./monitoringSettings.logic"

const view = (o: Partial<SettingsView["saved"]> = {}, off: string[] = []): SettingsView => ({
  saved: { threshold: null, backdatedDays: null, duplicateWindowDays: null, lookbackDays: null, disabledRules: off, ...o },
  builtInThreshold: 50000, builtInBackdatedDays: 30, builtInDuplicateWindowDays: 3, builtInLookbackDays: 90,
  rules: [{ code: "WEEKEND_POSTING", description: "w", enabled: !off.includes("WEEKEND_POSTING") }, { code: "SOD_CONFLICT", description: "s", enabled: true }],
})
describe("monitoring settings logic", () => {
  it("builds a form from the saved settings", () => {
    expect(toForm(view({ threshold: 75000, lookbackDays: 120 }, ["WEEKEND_POSTING"]))).toEqual({ threshold: "75000", backdatedDays: "", duplicateWindowDays: "", lookbackDays: "120", off: ["WEEKEND_POSTING"] })
  })
  it("sends empty boxes as null", () => {
    expect(toRequest({ threshold: "", backdatedDays: "14", duplicateWindowDays: "0", lookbackDays: "", off: ["B", "A"] })).toEqual({ threshold: null, backdatedDays: 14, duplicateWindowDays: 0, lookbackDays: null, disabledRules: ["A", "B"] })
  })
  it("checks the form", () => {
    const ok = toForm(view())
    expect(formProblem(ok)).toBeNull()
    expect(formProblem({ ...ok, threshold: "0" })).not.toBeNull(); expect(formProblem({ ...ok, threshold: "abc" })).not.toBeNull(); expect(formProblem({ ...ok, threshold: "2000000000" })).not.toBeNull()
    expect(formProblem({ ...ok, backdatedDays: "0" })).not.toBeNull(); expect(formProblem({ ...ok, backdatedDays: "366" })).not.toBeNull(); expect(formProblem({ ...ok, backdatedDays: "1.5" })).not.toBeNull()
    expect(formProblem({ ...ok, duplicateWindowDays: "0" })).toBeNull(); expect(formProblem({ ...ok, duplicateWindowDays: "31" })).not.toBeNull()
    expect(formProblem({ ...ok, lookbackDays: "401" })).not.toBeNull()
  })
  it("tracks changes and toggles", () => {
    const v = view(); const f = toForm(v)
    expect(sameAsSaved(f, v)).toBe(true)
    const off = toggleRule(f, "SOD_CONFLICT", false)
    expect(off.off).toEqual(["SOD_CONFLICT"]); expect(sameAsSaved(off, v)).toBe(false)
    expect(toggleRule(off, "SOD_CONFLICT", true).off).toEqual([])
  })
  it("words the rules off line", () => {
    expect(rulesOffText({ threshold: "", backdatedDays: "", duplicateWindowDays: "", lookbackDays: "", off: [] })).toBe("Every rule is on.")
    expect(rulesOffText({ threshold: "", backdatedDays: "", duplicateWindowDays: "", lookbackDays: "", off: ["A"] })).toContain("1 rule is switched off")
    expect(rulesOffText({ threshold: "", backdatedDays: "", duplicateWindowDays: "", lookbackDays: "", off: ["A", "B"] })).toContain("2 rules are switched off")
  })
})
