import { describe, it, expect } from "vitest"
import { toCsv } from "./agCrops.logic"
import { approvalText, budgetCsvRows, budgetFileName, budgetPrintHtml, esc, WARNING } from "./agBudgets.export"
import type { BudgetDetail, CategoryResult, EnterpriseResult } from "./agBudgets.logic"

const cats = (o: Record<string, Partial<CategoryResult>> = {}): CategoryResult[] =>
  (["REVENUE", "RECORDED_COSTS", "LABOUR", "EQUIPMENT", "FUEL", "OTHER_DIRECT"] as const).map(category => ({
    category, budget: null, actual: 0, difference: 0, percent: null, state: "NOTHING" as const, ...(o[category] ?? {}),
  }))
const ent = (name: string, o: Partial<EnterpriseResult> = {}): EnterpriseResult => ({
  enterpriseId: "e1", enterpriseName: name, budgetCost: 1000, actualCost: 1500.456, budgetMargin: 4000, actualMargin: 2500,
  categories: cats({ FUEL: { budget: 1000, actual: 1500.456, difference: 500.456, percent: 150, state: "OVER" }, REVENUE: { budget: 5000, actual: 4000, difference: -1000, percent: 80, state: "BELOW_PLAN" } }), ...o,
})
const detail = (o: Partial<BudgetDetail["summary"]> = {}, name = "Maize"): BudgetDetail => ({
  summary: { id: "b1", farmId: "f1", kind: "SEASON", seasonId: "s1", seasonName: "2027", periodStart: null, periodEnd: null, name: "Maize 2027", revision: 2, status: "APPROVED",
    preparedBy: "a", preparedByName: "Alice", approvedByName: "Bob", approvedAt: "2026-12-26T09:00:00Z", updatedAt: "2026-12-26T09:00:00Z", ...o },
  notes: "Dry year", lines: [], enterprises: [ent(name)], total: ent("Whole season", { enterpriseId: null }), notesAboutActuals: ["Labour is understated."],
})

describe("approvalText", () => {
  it("a draft says it is not approved; an approved budget names who and when; a replaced one says so", () => {
    expect(approvalText(detail({ status: "DRAFT", approvedByName: null, approvedAt: null }))).toBe("Draft, not approved (lines by Alice)")
    expect(approvalText(detail())).toBe("Approved by Bob on 2026-12-26")
    expect(approvalText(detail({ status: "SUPERSEDED" }))).toContain("replaced by a newer approved budget")
  })
})

describe("budgetCsvRows", () => {
  const rows = budgetCsvRows(detail(), { farm: "Kloof", generatedOn: "2026-12-26" })
  it("carries the farm, covers, status, date and the gross-only warning", () => {
    const flat = rows.map(r => r.join("|")).join("\n")
    expect(flat).toContain("Farm|Kloof"); expect(flat).toContain("Covers|Crops, 2027"); expect(flat).toContain("Approved by Bob"); expect(flat).toContain(WARNING)
  })
  it("writes money as plain numbers to two places and states in words, leaving the difference empty when there is no budget line", () => {
    const fuel = rows.find(r => r[1] === "Fuel")!
    expect(fuel).toEqual(["Maize", "Fuel", 1000, 1500.46, 500.46, 150, "Over budget"])
    const labour = rows.find(r => r[0] === "Maize" && r[1] === "Labour")!
    expect(labour).toEqual(["Maize", "Labour", null, 0, null, null, ""])
  })
  it("includes cost and margin rows for every enterprise and the whole season, and the notes", () => {
    expect(rows.filter(r => r[1] === "Gross margin")).toHaveLength(2)
    expect(rows.filter(r => r[1] === "Direct costs")).toHaveLength(2)
    expect(rows.some(r => r[0] === "Budget notes")).toBe(true)
    expect(rows.some(r => r[0] === "Labour is understated.")).toBe(true)
  })
  it("a name that starts like a formula is neutralised by toCsv", () => {
    const csv = toCsv(budgetCsvRows(detail({}, "=HYPERLINK(\"x\")"), { farm: "+SUM(A1)", generatedOn: "2026-12-26" }))
    expect(csv).toContain("'=HYPERLINK"); expect(csv).toContain("'+SUM(A1)")
  })
})

describe("budgetFileName", () => {
  it("is letters, digits and dashes only", () => {
    expect(budgetFileName("Kloof & Sons/Farm", "Maize 2027!", 2, "2026-12-26")).toBe("budget-kloof-sons-farm-maize-2027-r2-2026-12-26.csv")
    expect(budgetFileName("../..", "", 1, "2026-12-26")).toBe("budget-farm-budget-r1-2026-12-26.csv")
  })
})

describe("budgetPrintHtml", () => {
  it("escapes names and notes, so a name with a tag prints as text", () => {
    const html = budgetPrintHtml(detail({ name: "<script>alert(1)</script>" }, "<img src=x onerror=alert(1)>"), { farm: "<b>Farm</b>", generatedOn: "2026-12-26" })
    expect(html).not.toContain("<script>alert"); expect(html).not.toContain("<img src=x"); expect(html).not.toContain("<b>Farm</b>")
    expect(html).toContain("&lt;script&gt;")
  })
  it("escapes the budget notes and the notes about the actuals", () => {
    const d = { ...detail(), notes: "<i>x</i>", notesAboutActuals: ["<u>y</u>"] }
    const html = budgetPrintHtml(d, { farm: "K", generatedOn: "x" })
    expect(html).not.toContain("<i>x</i>"); expect(html).not.toContain("<u>y</u>"); expect(html).toContain("&lt;i&gt;x&lt;/i&gt;")
  })
  it("writes over budget and below plan as words, shows approval and the warning", () => {
    const html = budgetPrintHtml(detail(), { farm: "Kloof", generatedOn: "2026-12-26" })
    expect(html).toContain("Over budget"); expect(html).toContain("Below plan"); expect(html).toContain("Approved by Bob on 2026-12-26")
    expect(html).toContain("Not net profit"); expect(html).toContain("Labour is understated.")
  })
  it("shows a dash, not zero, where there is no budget line", () => {
    expect(budgetPrintHtml(detail(), { farm: "K", generatedOn: "x" })).toContain("<td>Labour</td><td class=\"n\">—</td>")
  })
})

describe("esc", () => { it("escapes the five characters", () => { expect(esc(`<>&"'`)).toBe("&lt;&gt;&amp;&quot;&#39;") }) })
