import { describe, it, expect } from "vitest"
import { ptpFormProblem, receiptProblem, cancelProblem, isOpenPtp } from "./ptp.logic"

const today = new Date(2026, 11, 9)
const ok = { amount: "500", dueDate: "2026-12-20", frequency: "ONE_OFF", additional: "", source: "PHONE_CALL", graceDays: "2" }

describe("ptp.logic", () => {
  it("accepts a complete promise", () => expect(ptpFormProblem(ok, today)).toBeNull())
  it("checks each field", () => {
    expect(ptpFormProblem({ ...ok, amount: "0" }, today)).toMatch(/amount/)
    expect(ptpFormProblem({ ...ok, dueDate: "" }, today)).toMatch(/date/)
    expect(ptpFormProblem({ ...ok, dueDate: "2026-12-01" }, today)).toMatch(/past/)
    expect(ptpFormProblem({ ...ok, source: "" }, today)).toMatch(/how/)
    expect(ptpFormProblem({ ...ok, graceDays: "31" }, today)).toMatch(/0 to 30/)
    expect(ptpFormProblem({ ...ok, frequency: "MONTHLY", additional: "61" }, today)).toMatch(/0 to 60/)
    expect(ptpFormProblem({ ...ok, frequency: "ONE_OFF", additional: "99" }, today)).toBeNull()
  })
  it("receipt and cancel", () => {
    expect(receiptProblem("")).not.toBeNull()
    expect(receiptProblem("10")).toBeNull()
    expect(cancelProblem("  ")).not.toBeNull()
    expect(isOpenPtp("ACTIVE")).toBe(true)
    expect(isOpenPtp("KEPT")).toBe(false)
  })
})
