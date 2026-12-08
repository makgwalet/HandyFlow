import { describe, expect, it } from "vitest"
import { flagText, lineLabel, linesText, orderAreas, providerProblem, providerText, summaryText, type AreaRow, type AssuranceMap, type ProviderRow } from "./assurance.logic"

const TODAY = "2026-12-08"
const area = (name: string, flags: string[] = []): AreaRow => ({ universeEntryId: name, name, risk: null, lines: [], providers: [], flags })
const prov = (extra: Partial<ProviderRow> = {}): ProviderRow => ({ id: "1", line: "SECOND", provider: "Risk team", activity: "Quarterly review", lastDone: "2026-10-01", everyMonths: 3, note: null, overdue: false, undated: false, ...extra })
const map = (s: Partial<AssuranceMap["summary"]>): AssuranceMap => ({ areas: [], summary: { areas: 5, noAssurance: 0, firstLineOnly: 0, overdue: 0, highRiskWithoutIndependent: 0, ...s }, notice: "" })

describe("assurance map", () => {
  it("checks an entry", () => {
    expect(providerProblem("SECOND", "Risk team", "Quarterly review", "2026-10-01", "3", TODAY)).toBeNull()
    expect(providerProblem("EXTERNAL", "Firm", "Annual audit", "", "", TODAY)).toBeNull()
    expect(providerProblem("FOURTH", "Risk team", "Quarterly review", "", "", TODAY)).not.toBeNull()
    expect(providerProblem("FIRST", "x", "Quarterly review", "", "", TODAY)).not.toBeNull()
    expect(providerProblem("FIRST", "Team", "abc", "", "", TODAY)).not.toBeNull()
    expect(providerProblem("FIRST", "Team", "Monthly check", "2026-12-09", "", TODAY)).not.toBeNull()
    for (const e of ["0", "61", "1.5", "abc"]) expect(providerProblem("FIRST", "Team", "Monthly check", "", e, TODAY), e).not.toBeNull()
  })
  it("words lines", () => {
    expect(lineLabel("THIRD")).toBe("Third line (internal audit)")
    expect(linesText([])).toBe("None")
    expect(linesText(["FIRST", "EXTERNAL"])).toBe("1st, External")
  })
  it("words a provider and flags", () => {
    expect(providerText(prov())).toBe("Second line: Risk team – Quarterly review (last done 2026-10-01, every 3 months)")
    expect(providerText(prov({ lastDone: null, everyMonths: 1, overdue: false }))).toBe("Second line: Risk team – Quarterly review (no date, every 1 month)")
    expect(providerText(prov({ overdue: true }))).toContain(", overdue")
    expect(flagText("ONLY_FIRST_LINE")).toContain("management")
  })
  it("summarises plainly", () => {
    expect(summaryText(map({}))).toBe("Nothing to look at.")
    expect(summaryText(map({ noAssurance: 2, overdue: 1 }))).toBe("2 with nobody listed; 1 with an overdue activity.")
  })
  it("puts flagged areas first", () => {
    expect(orderAreas([area("b"), area("c", ["OVERDUE"]), area("a"), area("d", ["NO_ASSURANCE", "OVERDUE"])]).map(a => a.name)).toEqual(["d", "c", "a", "b"])
  })
})
