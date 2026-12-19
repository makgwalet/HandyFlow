import { describe, expect, it } from "vitest"
import { gapText, hasUnrecorded } from "./posTaxClasses.logic"

describe("tax class report text", () => {
  it("says nothing when the lines and the sales agree", () => {
    expect(gapText({ vatDifference: 0, totalDifference: "0.00" })).toBeNull()
  })
  it("names the gap in rand and sends the reader to an accountant", () => {
    expect(gapText({ vatDifference: "-1.50", totalDifference: "-11.50" })).toMatch(/R-11\.50 in total and R-1\.50 in VAT.*accountant/)
  })
  it("flags takings with no recorded class", () => {
    expect(hasUnrecorded({ lines: [{ taxClass: "NOT_RECORDED", label: "x", net: 1, vat: 0, gross: 1 }] })).toBe(true)
    expect(hasUnrecorded({ lines: [{ taxClass: "STANDARD", label: "x", net: 1, vat: 0, gross: 1 }] })).toBe(false)
  })
})
