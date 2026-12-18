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
