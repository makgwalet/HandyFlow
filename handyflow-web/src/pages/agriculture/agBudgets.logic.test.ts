import { describe, it, expect } from "vitest"
import {
  amountProblem, budgetActions, budgetRightsOf, gridFromLines, gridProblem, key, linesFromGrid, newBudgetProblem, coversText, percentText, sortBudgets, stateTone,
  type BudgetSummary,
} from "./agBudgets.logic"

const b = (o: Partial<BudgetSummary>): BudgetSummary => ({
  id: "b1", farmId: "f1", kind: "SEASON", seasonId: "s1", seasonName: "2027", periodStart: null, periodEnd: null, name: "Maize", revision: 1, status: "DRAFT", preparedBy: "alice", preparedByName: "Alice",
  approvedByName: null, approvedAt: null, updatedAt: "2026-12-26T08:00:00Z", ...o,
})
const all = budgetRightsOf(["AGRICULTURE_READ", "AGRICULTURE_FINANCE", "INVOICE_READ", "AGRICULTURE_BUDGET_MANAGE"])

describe("budget rights", () => {
  it("seeing needs finance and invoice rights; writing needs the budget right and read as well", () => {
    expect(budgetRightsOf(["AGRICULTURE_FINANCE"])).toEqual({ see: false, manage: false })
    expect(budgetRightsOf(["AGRICULTURE_FINANCE", "INVOICE_READ"])).toEqual({ see: true, manage: false })
    expect(budgetRightsOf(["AGRICULTURE_BUDGET_MANAGE", "AGRICULTURE_READ"]).manage).toBe(false)
    expect(all).toEqual({ see: true, manage: true })
    expect(budgetRightsOf(null)).toEqual({ see: false, manage: false })
  })
})

describe("budgetActions", () => {
  it("a draft: the person who wrote the lines may edit and delete but is not offered approve", () => {
    expect(budgetActions(b({}), all, "alice")).toEqual(["editLines", "delete"])
    expect(budgetActions(b({}), all, "bob")).toEqual(["editLines", "approve", "delete"])
  })
  it("an approved budget can only be revised, and a replaced one nothing", () => {
    expect(budgetActions(b({ status: "APPROVED" }), all, "bob")).toEqual(["revise"])
    expect(budgetActions(b({ status: "SUPERSEDED" }), all, "bob")).toEqual([])
  })
  it("someone without the right is offered nothing", () => {
    expect(budgetActions(b({}), budgetRightsOf(["AGRICULTURE_FINANCE", "INVOICE_READ"]), "bob")).toEqual([])
  })
})

describe("amounts and the grid", () => {
  it("accepts whole amounts, two decimals and a comma, and an empty cell; refuses the rest", () => {
    for (const ok of ["", "  ", "0", "1500", "1500.5", "1500,50", "1 500"]) expect(amountProblem(ok)).toBeNull()
    for (const bad of ["-5", "1.234", "abc", "1e3", "1000000000000"]) expect(amountProblem(bad)).not.toBeNull()
  })
  it("turns the grid into lines, leaving empty and invalid cells out", () => {
    const grid = { [key("e1", "FUEL")]: "1 200,50", [key(null, "LABOUR")]: "300", [key("e1", "REVENUE")]: "", [key("e2", "FUEL")]: "oops" }
    expect(linesFromGrid(grid)).toEqual([
      { enterpriseId: "e1", category: "FUEL", amount: 1200.5 }, { enterpriseId: null, category: "LABOUR", amount: 300 },
    ])
    expect(gridProblem(grid)).not.toBeNull()
    expect(gridProblem({ [key("e1", "FUEL")]: "5" })).toBeNull()
  })
  it("fills the grid back from saved lines", () => {
    expect(gridFromLines([{ enterpriseId: null, category: "FUEL", amount: 12.5 }])).toEqual({ "none|FUEL": "12.5" })
  })
})

describe("small helpers", () => {
  it("only over budget and below plan draw the eye", () => {
    expect(stateTone("OVER")).toBe("bad"); expect(stateTone("BELOW_PLAN")).toBe("bad")
    expect(stateTone("NOT_BUDGETED")).toBe("muted"); expect(stateTone("WITHIN")).toBe("ok")
  })
  it("percent text is one decimal or a dash", () => {
    expect(percentText(null)).toBe("—"); expect(percentText(33.3)).toContain("33")
  })
  it("a new budget needs a season and a name", () => {
    expect(newBudgetProblem({ seasonId: "", name: "x" })).not.toBeNull()
    expect(newBudgetProblem({ seasonId: "s", name: " " })).not.toBeNull()
    expect(newBudgetProblem({ seasonId: "s", name: "x".repeat(201) })).not.toBeNull()
    expect(newBudgetProblem({ seasonId: "s", name: "Maize" })).toBeNull()
  })
  it("a date-range budget needs both dates, in order, within two years", () => {
    const f = { kind: "PERIOD" as const, seasonId: "", name: "Livestock", periodStart: "2027-03-01", periodEnd: "2028-02-28" }
    expect(newBudgetProblem(f)).toBeNull()
    expect(newBudgetProblem({ ...f, periodEnd: "" })).not.toBeNull()
    expect(newBudgetProblem({ ...f, periodStart: "" })).not.toBeNull()
    expect(newBudgetProblem({ ...f, periodEnd: "2027-02-28" })).not.toBeNull()
    expect(newBudgetProblem({ ...f, periodStart: "2027-03-01", periodEnd: "2029-03-01" })).not.toBeNull()
    expect(newBudgetProblem({ ...f, periodStart: "2027-03-01", periodEnd: "2029-02-28" })).toBeNull()   // 730 days
    expect(newBudgetProblem({ ...f, periodStart: "2027-03-01", periodEnd: "2029-03-01" })).toContain("731")
  })
  it("says in words what a budget covers", () => {
    expect(coversText(b({}))).toBe("Crops, 2027")
    expect(coversText(b({ kind: "PERIOD", seasonName: null, periodStart: "2027-03-01", periodEnd: "2028-02-28" }))).toBe("Livestock, 2027-03-01 to 2028-02-28")
  })
  it("sorts by season and the newest revision first", () => {
    const out = sortBudgets([b({ id: "1", revision: 1 }), b({ id: "2", revision: 2 }), b({ id: "3", seasonName: "2026" })])
    expect(out.map(r => r.id)).toEqual(["3", "2", "1"])
  })
})
