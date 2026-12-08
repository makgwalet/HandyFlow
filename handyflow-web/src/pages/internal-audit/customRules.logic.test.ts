import { describe, it, expect } from "vitest"
import { MAX_RULES, emptyForm, formProblem, limitText, ruleSummary, previewText, toForm, toRequest, type CustomRule } from "./customRules.logic"

const form = (o = {}) => ({ ...emptyForm(), name: "Large cash payments", minAmount: "5000", ...o })

describe("custom monitoring rules logic", () => {
  it("needs a name and at least one condition", () => {
    expect(formProblem(emptyForm())).toContain("name")
    expect(formProblem(form({ minAmount: "" }))).toContain("at least one condition")
    expect(formProblem(form())).toBeNull()
    expect(formProblem(form({ minAmount: "", weekendOnly: true }))).toBeNull()
    expect(formProblem(form({ minAmount: "", textContains: "loan" }))).toBeNull()
  })
  it("checks amounts and words", () => {
    expect(formProblem(form({ minAmount: "0" }))).toContain("lowest")
    expect(formProblem(form({ minAmount: "abc" }))).toContain("lowest")
    expect(formProblem(form({ maxAmount: "-5" }))).toContain("highest")
    expect(formProblem(form({ minAmount: "500", maxAmount: "100" }))).toContain("cannot be above")
    expect(formProblem(form({ textContains: "x" }))).toContain("2 to 100")
  })
  it("builds the request, dropping empty boxes and manual-only for bank rules", () => {
    expect(toRequest(form({ textContains: "  cash " }))).toEqual({ name: "Large cash payments", source: "JOURNAL", minAmount: 5000, maxAmount: null, textContains: "cash", weekendOnly: false, manualOnly: false, severity: "MEDIUM" })
    expect(toRequest(form({ source: "BANK_PAYMENT", manualOnly: true }), false)).toMatchObject({ manualOnly: false, enabled: false })
    expect(toRequest(form({ manualOnly: true })).manualOnly).toBe(true)
  })
  it("round-trips a saved rule into a form", () => {
    const r: CustomRule = { id: "1", code: "CUSTOM_AB", name: "N rule", source: "BANK_PAYMENT", minAmount: null, maxAmount: 900, textContains: null, weekendOnly: true, manualOnly: false, severity: "LOW", enabled: true, conditions: "amount of at most R900.00" }
    expect(toForm(r)).toEqual({ name: "N rule", source: "BANK_PAYMENT", minAmount: "", maxAmount: "900", textContains: "", weekendOnly: true, manualOnly: false, severity: "LOW" })
    expect(ruleSummary(r)).toBe("Bank payments: amount of at most R900.00")
  })
  it("tells how many rules are used", () => {
    expect(limitText(3)).toBe("3 of 20 rules used.")
    expect(limitText(MAX_RULES)).toContain("reached the limit")
  })
  it("says what a preview found", () => {
    const p = { matches: 0, samples: [], wouldBeCapped: false, lookbackDays: 90 }
    expect(previewText(p)).toBe("Nothing in the last 90 days matches this rule.")
    expect(previewText({ ...p, matches: 1 })).toBe("1 item in the last 90 days matches this rule.")
    expect(previewText({ ...p, matches: 12 })).toBe("12 items in the last 90 days match this rule.")
    expect(previewText({ ...p, matches: 500, wouldBeCapped: true })).toContain("narrow the rule")
  })
})
