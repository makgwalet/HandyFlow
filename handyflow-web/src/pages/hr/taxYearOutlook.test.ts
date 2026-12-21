import { describe, it, expect } from "vitest"
import { outlookHeadline, outlookUrgent, yearName, type TaxYearOutlook } from "./taxYearOutlook.logic"

const base: TaxYearOutlook = { currentYear: 2027, currentReady: true, nextYear: 2028, nextReady: false, nextStarts: "2027-03-01", daysUntilNextStarts: 28, warn: true }

describe("tax tables outlook", () => {
  it("names a year the way SARS does", () => {
    expect(yearName(2028)).toBe("2028 (from 1 March 2027)")
  })
  it("says nothing when no warning is needed or nothing is known", () => {
    expect(outlookHeadline(undefined)).toBeNull()
    expect(outlookHeadline({ ...base, warn: false })).toBeNull()
    expect(outlookUrgent(undefined)).toBe(false)
    expect(outlookUrgent({ ...base, warn: false, daysUntilNextStarts: 1 })).toBe(false)
  })
  it("warns that next year's tables are missing and counts the days", () => {
    expect(outlookHeadline(base)).toBe("Tax tables for tax year 2028 (from 1 March 2027) are not approved yet. Pay runs dated from 1 March 2027 will be refused until they are. That date is 28 days away.")
    expect(outlookHeadline({ ...base, daysUntilNextStarts: 1 })).toContain("That date is 1 day away.")
  })
  it("does not talk about days once the year has started", () => {
    const h = outlookHeadline({ ...base, daysUntilNextStarts: 0 })!
    expect(h).not.toContain("days")
    expect(h.endsWith("will be refused until they are.")).toBe(true)
  })
  it("puts a missing current year first", () => {
    const h = outlookHeadline({ ...base, currentReady: false })!
    expect(h).toContain("no approved tax tables for tax year 2027 (from 1 March 2026)")
    expect(h).not.toContain("2028")
  })
  it("is urgent when the current year is missing or the next starts within 14 days", () => {
    expect(outlookUrgent(base)).toBe(false)
    expect(outlookUrgent({ ...base, daysUntilNextStarts: 14 })).toBe(true)
    expect(outlookUrgent({ ...base, daysUntilNextStarts: 15 })).toBe(false)
    expect(outlookUrgent({ ...base, currentReady: false })).toBe(true)
  })
})
