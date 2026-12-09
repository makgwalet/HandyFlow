import { describe, it, expect } from "vitest"
import { parseSkills, collectorProblem, EMPTY_COLLECTOR, ruleProblem, EMPTY_RULE, scopeProblem, canApply, planSummary, utilisationText, ruleToForm } from "./allocation.logic"

describe("allocation.logic", () => {
  it("parses skills", () => {
    expect(parseSkills(" Legal, legal ,Hardship,, ")).toEqual(["legal", "hardship"])
    expect(parseSkills("")).toEqual([])
    expect(parseSkills(Array.from({ length: 30 }, (_, i) => "s" + i).join(",")).length).toBe(20)
  })
  it("checks a collector", () => {
    const ok = { ...EMPTY_COLLECTOR, userId: "u1", userName: "Thandi" }
    expect(collectorProblem(ok)).toBeNull()
    expect(collectorProblem({ ...ok, userId: "" })).toMatch(/user/)
    expect(collectorProblem({ ...ok, maxOpenCases: "2.5" })).toMatch(/whole/)
    expect(collectorProblem({ ...ok, maxCaseValue: "0" })).toMatch(/largest/)
    expect(collectorProblem({ ...ok, maxPortfolioValue: "-5" })).toMatch(/portfolio/)
  })
  it("checks a rule", () => {
    const ok = { ...EMPTY_RULE, name: "Large debts" }
    expect(ruleProblem(ok)).toBeNull()
    expect(ruleProblem({ ...ok, name: "" })).toMatch(/Name/)
    expect(ruleProblem({ ...ok, ruleOrder: "" })).toMatch(/order/)
    expect(ruleProblem({ ...ok, minBalance: "500", maxBalance: "100" })).toMatch(/more than the largest/)
    expect(ruleProblem({ ...ok, minAgeDays: "90", maxAgeDays: "30" })).toMatch(/youngest/)
    expect(ruleProblem({ ...ok, maxAgeDays: "1.5" })).toMatch(/whole/)
  })
  it("scope, apply and summaries", () => {
    expect(scopeProblem("FROM_USER", "")).not.toBeNull()
    expect(scopeProblem("UNASSIGNED", "")).toBeNull()
    const plan = { scope: "UNASSIGNED", assignments: [{}], unallocated: [] }
    expect(canApply(plan, { scope: "UNASSIGNED", from: "" }, "UNASSIGNED", "")).toBe(true)
    expect(canApply(plan, { scope: "UNASSIGNED", from: "" }, "UNAVAILABLE", "")).toBe(false)
    expect(canApply(null, null, "UNASSIGNED", "")).toBe(false)
    expect(canApply({ ...plan, assignments: [] }, { scope: "UNASSIGNED", from: "" }, "UNASSIGNED", "")).toBe(false)
    expect(canApply({ ...plan, scope: "FROM_USER" }, { scope: "FROM_USER", from: "u1" }, "FROM_USER", "u2")).toBe(false)
    expect(planSummary({ scope: "X", assignments: [{}, {}], unallocated: [{}] })).toBe("2 cases would be assigned, 1 could not be placed.")
    expect(planSummary({ scope: "X", assignments: [], unallocated: [] })).toBe("Nothing to allocate.")
    expect(utilisationText({ openCases: 4, maxOpenCases: 10, utilisationPercent: 40 })).toBe("4 of 10 cases (40%)")
    expect(utilisationText({ openCases: 4 })).toBe("4 cases")
  })
  it("turns a saved rule into form fields", () => {
    const f = ruleToForm({ name: "Big", ruleOrder: 5, minBalance: 100, maxBalance: null, minAgeDays: 0, requiredTeam: "Legal", minTier: "SENIOR", strategy: null })
    expect(f).toMatchObject({ name: "Big", ruleOrder: "5", minBalance: "100", maxBalance: "", minAgeDays: "0", maxAgeDays: "", requiredTeam: "Legal", requiredSkill: "", minTier: "SENIOR", strategy: "" })
    expect(ruleProblem(f)).toBeNull()
  })
})
