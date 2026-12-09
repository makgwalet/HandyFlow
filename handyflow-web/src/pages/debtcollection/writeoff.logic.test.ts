import { describe, it, expect } from "vitest"
import { requestProblem, declineProblem, canDecide } from "./writeoff.logic"

describe("write-off logic", () => {
  it("accepts a good request", () => { expect(requestProblem("400", "Debtor untraceable", 1000)).toBeNull() })
  it("refuses a missing, zero or too large amount", () => {
    expect(requestProblem("", "Debtor untraceable", 1000)).toMatch(/more than zero/)
    expect(requestProblem("0", "Debtor untraceable", 1000)).toMatch(/more than zero/)
    expect(requestProblem("1000.01", "Debtor untraceable", 1000)).toMatch(/more than the amount outstanding/)
  })
  it("needs a reason", () => { expect(requestProblem("10", "  ab ", 1000)).toMatch(/reason/) })
  it("needs a reason to decline", () => { expect(declineProblem("no")).toMatch(/reason/); expect(declineProblem("Debtor has paid")).toBeNull() })
  it("only supervisors decide waiting requests", () => {
    expect(canDecide({ status: "PENDING" }, true)).toBe(true)
    expect(canDecide({ status: "PENDING" }, false)).toBe(false)
    expect(canDecide({ status: "APPROVED" }, true)).toBe(false)
  })
})
