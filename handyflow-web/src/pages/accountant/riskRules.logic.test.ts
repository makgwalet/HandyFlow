import { describe, it, expect } from "vitest"
import { parseCountries, draftProblem, changes, type RuleDraft } from "./riskRules.logic"

const keys = ["A", "B", "HIGH_RISK_COUNTRY"]
const ok = (): RuleDraft => ({ effectiveFrom: "2026-12-10", summary: "Raise PEP weights", points: { A: 1, B: 2, HIGH_RISK_COUNTRY: 0 }, mediumFrom: 3, highFrom: 6, countries: "" })

describe("risk rule helpers", () => {
  it("parses countries", () => {
    expect(parseCountries("")).toEqual([])
    expect(parseCountries("ir, KP, ir")).toEqual(["IR", "KP"])
    expect(parseCountries("IRN")).toBeNull()
    expect(parseCountries("ZA,,GB")).toBeNull()
  })
  it("accepts a good draft", () => expect(draftProblem(ok(), keys)).toBe(""))
  it("checks the basics", () => {
    expect(draftProblem({ ...ok(), effectiveFrom: "" }, keys)).toMatch(/date/)
    expect(draftProblem({ ...ok(), summary: " " }, keys)).toMatch(/summary/)
    expect(draftProblem({ ...ok(), summary: "x".repeat(301) }, keys)).toMatch(/300/)
  })
  it("checks points", () => {
    expect(draftProblem({ ...ok(), points: { ...ok().points, A: 11 } }, keys)).toMatch(/0 to 10/)
    expect(draftProblem({ ...ok(), points: { ...ok().points, A: 1.5 } }, keys)).toMatch(/whole number/)
    expect(draftProblem({ ...ok(), points: { A: 1, HIGH_RISK_COUNTRY: 0 } as any }, keys)).toMatch(/whole number/)
  })
  it("checks thresholds", () => {
    expect(draftProblem({ ...ok(), mediumFrom: 0 }, keys)).toMatch(/Medium/)
    expect(draftProblem({ ...ok(), mediumFrom: 5, highFrom: 5 }, keys)).toMatch(/High/)
  })
  it("needs countries when country points are given", () => {
    const d = { ...ok(), points: { ...ok().points, HIGH_RISK_COUNTRY: 3 } }
    expect(draftProblem(d, keys)).toMatch(/no countries/)
    expect(draftProblem({ ...d, countries: "IR" }, keys)).toBe("")
    expect(draftProblem({ ...d, countries: "IRN" }, keys)).toMatch(/two-letter/)
  })
  it("lists changed factors only", () => {
    expect(changes({ A: 1, B: 2 }, { A: 1, B: 4 }, ["A", "B"])).toEqual(["B: 2 → 4"])
    expect(changes({ A: 1 }, { A: 1 }, ["A"])).toEqual([])
  })
})
