import { describe, it, expect } from "vitest"
import { asDipTolerance, dipToleranceRequest, dipToleranceSummary, toText, DIP_NONE } from "./dipToleranceOps"

describe("dip tolerance", () => {
  it("ignores generic answers from other tests", () => {
    expect(asDipTolerance({ data: [] })).toEqual(DIP_NONE)
    expect(asDipTolerance(null)).toEqual(DIP_NONE)
  })
  it("reads a real setting and round-trips through text", () => {
    const d = asDipTolerance({ toleranceLitres: 50, tolerancePct: null, smsLitres: "300", smsPct: null })
    expect(d).toEqual({ toleranceLitres: 50, tolerancePct: null, smsLitres: 300, smsPct: null })
    expect(toText(d)).toEqual({ toleranceLitres: "50", tolerancePct: "", smsLitres: "300", smsPct: "" })
  })
  it("blank means not set; a comma is a decimal point", () => {
    expect(dipToleranceRequest({ toleranceLitres: "", tolerancePct: "0,5", smsLitres: "", smsPct: "" })).toEqual({ ok: { toleranceLitres: null, tolerancePct: 0.5, smsLitres: null, smsPct: null } })
  })
  it("refuses negatives, words and over 100%", () => {
    expect(dipToleranceRequest({ toleranceLitres: "-1", tolerancePct: "", smsLitres: "", smsPct: "" })).toHaveProperty("problem")
    expect(dipToleranceRequest({ toleranceLitres: "abc", tolerancePct: "", smsLitres: "", smsPct: "" })).toHaveProperty("problem")
    expect(dipToleranceRequest({ toleranceLitres: "", tolerancePct: "101", smsLitres: "", smsPct: "" })).toHaveProperty("problem")
  })
  it("refuses an SMS limit below the tolerance in the same unit", () => {
    expect(dipToleranceRequest({ toleranceLitres: "100", tolerancePct: "", smsLitres: "50", smsPct: "" })).toHaveProperty("problem")
    expect(dipToleranceRequest({ toleranceLitres: "", tolerancePct: "2", smsLitres: "", smsPct: "1" })).toHaveProperty("problem")
    expect(dipToleranceRequest({ toleranceLitres: "50", tolerancePct: "", smsLitres: "300", smsPct: "" })).toHaveProperty("ok")
  })
  it("says in plain words what is in force", () => {
    expect(dipToleranceSummary(DIP_NONE)).toBe("Every shortfall below the book raises an alert. Every alert also goes by SMS.")
    expect(dipToleranceSummary({ toleranceLitres: 50, tolerancePct: 0.5, smsLitres: 300, smsPct: null }))
      .toBe("A shortfall up to 50 L or 0.5% of the book is recorded without an alert. A shortfall above 300 L also goes by SMS; a smaller one is in-app and email only.")
  })
})
