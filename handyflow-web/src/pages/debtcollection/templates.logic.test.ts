import { describe, it, expect } from "vitest"
import { placeholders, unsupported, templateProblem, preview, EMPTY_TEMPLATE } from "./templates.logic"

describe("templates.logic", () => {
  it("finds placeholders once each, allowing spaces", () => { expect(placeholders("Hi {{debtorName}}, {{ caseNumber }} {{debtorName}}")).toEqual(["debtorName", "caseNumber"]) })
  it("flags only unsupported ones", () => { expect(unsupported("{{debtorName}} {{custom.ref}} {{amount}} {{caseNumbr}}")).toEqual(["amount", "caseNumbr"]) })
  it("checks the form", () => {
    expect(templateProblem(EMPTY_TEMPLATE)).toMatch(/code/)
    expect(templateProblem({ ...EMPTY_TEMPLATE, code: "bad code", body: "x" })).toMatch(/letters, numbers/)
    expect(templateProblem({ ...EMPTY_TEMPLATE, code: "A", body: "" })).toMatch(/message text/)
    expect(templateProblem({ ...EMPTY_TEMPLATE, code: "A", channel: "EMAIL", body: "x" })).toMatch(/subject/)
    expect(templateProblem({ ...EMPTY_TEMPLATE, code: "A", body: "Pay {{amount}}" })).toMatch(/Not allowed: \{\{amount\}\}/)
    expect(templateProblem({ ...EMPTY_TEMPLATE, code: "A", body: "Dear {{debtorName}}, ref {{custom.ref}}" })).toBeNull()
  })
  it("previews built-ins and leaves custom ones visible", () => { expect(preview("Dear {{debtorName}} ({{custom.ref}})")).toBe("Dear A. Debtor ({{custom.ref}})") })
})
