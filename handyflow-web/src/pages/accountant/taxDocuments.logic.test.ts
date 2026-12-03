import { describe, expect, it } from "vitest"
import { creditDraftProblem, DOC_LABEL, LEDGER_EFFECT_TEXT } from "./taxDocuments.logic"

describe("creditDraftProblem", () => {
  it("accepts a valid draft", () => expect(creditDraftProblem("200.00", "30.00", "Overbilled")).toBeNull())
  it("accepts zero VAT", () => expect(creditDraftProblem("200", "0", "Exempt fee")).toBeNull())
  it("refuses a zero, negative, blank or over-precise amount", () => {
    for (const s of ["0", "-5", "", "abc", "10.005"]) expect(creditDraftProblem(s, "0", "x")).not.toBeNull()
  })
  it("refuses a bad VAT amount or missing reason", () => {
    expect(creditDraftProblem("10", "1.234", "x")).not.toBeNull()
    expect(creditDraftProblem("10", "1.50", "  ")).not.toBeNull()
  })
})
describe("labels", () => {
  it("cover both document types and both ledger effects", () => {
    expect(Object.keys(DOC_LABEL).sort()).toEqual(["CREDIT_NOTE", "TAX_INVOICE"])
    expect(Object.keys(LEDGER_EFFECT_TEXT).sort()).toEqual(["FEE_NOTE", "NOT_POSTED"])
  })
})
