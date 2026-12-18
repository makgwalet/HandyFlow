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
