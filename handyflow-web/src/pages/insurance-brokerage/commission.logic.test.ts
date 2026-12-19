import { describe, expect, it } from "vitest"
import { COMMISSION_TONE } from "./commission.logic"

describe("commission status colours", () => {
  it("colours the status the server really sends for a part-paid invoice", () => {
    expect(COMMISSION_TONE["PARTIAL"]).toBe("warning")
  })
  it("still colours the older spelling", () => {
    expect(COMMISSION_TONE["PARTIALLY_PAID"]).toBe("warning")
  })
  it("has a colour for every status the server can send", () => {
    for (const s of ["DRAFT", "SENT", "PARTIAL", "PAID"]) expect(COMMISSION_TONE[s]).toBeDefined()
  })
})

import { vatRateProblem } from "./commission.logic"
describe("vat rate entry", () => {
  it("accepts 0 and a normal rate", () => { expect(vatRateProblem("0")).toBeNull(); expect(vatRateProblem(" 15 ")).toBeNull(); expect(vatRateProblem("100")).toBeNull() })
  it("refuses empty, negative, too big and words", () => {
    for (const bad of ["", "  ", "-1", "100.1", "abc"]) expect(vatRateProblem(bad)).not.toBeNull()
  })
})

import { agreementProblem } from "./commission.logic"
describe("agreement entry", () => {
  const ok = { insurerId: "i1", ratePct: "12.5", from: "2026-01-01", to: "" }
  it("accepts a normal agreement with no end date", () => { expect(agreementProblem(ok)).toBeNull(); expect(agreementProblem({ ...ok, ratePct: "0" })).toBeNull() })
  it("needs an insurer, a rate and a start", () => {
    expect(agreementProblem({ ...ok, insurerId: "" })).not.toBeNull()
    expect(agreementProblem({ ...ok, ratePct: "" })).not.toBeNull()
    expect(agreementProblem({ ...ok, from: "" })).not.toBeNull()
  })
  it("keeps the rate between 0 and 100", () => {
    expect(agreementProblem({ ...ok, ratePct: "100.5" })).not.toBeNull()
    expect(agreementProblem({ ...ok, ratePct: "-1" })).not.toBeNull()
    expect(agreementProblem({ ...ok, ratePct: "x" })).not.toBeNull()
  })
  it("refuses an end before the start", () => { expect(agreementProblem({ ...ok, to: "2025-12-31" })).not.toBeNull(); expect(agreementProblem({ ...ok, to: "2026-01-01" })).toBeNull() })
})

import { activationMessage, bankAccountLabel } from "./commission.logic"
describe("activation and bank wording", () => {
  it("says an invoice was raised when there is a premium", () => expect(activationMessage("activated", 1200)).toBe("Policy activated — commission invoice raised"))
  it("says no invoice was raised with no premium", () => {
    expect(activationMessage("activated", 0)).toContain("no commission invoice was raised")
    expect(activationMessage("renewed", null)).toBe("Policy renewed — no commission invoice was raised because the premium is zero")
  })
  it("flags a bank account not linked to the ledger", () => {
    expect(bankAccountLabel({ name: "FNB", linked: true })).toBe("FNB")
    expect(bankAccountLabel({ name: "FNB", linked: false })).toBe("FNB (not linked to the ledger)")
  })
})
