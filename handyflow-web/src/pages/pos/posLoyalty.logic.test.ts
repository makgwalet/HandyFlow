import { describe, it, expect } from "vitest"
import { entryText, memberStatusText, parseEarnRate, reportTrouble, signedPoints, withdrawProblem } from "./posLoyalty.logic"

describe("parseEarnRate", () => {
  it("accepts blank as no earning and a sensible number as itself", () => {
    expect(parseEarnRate("")).toEqual({ ok: true, value: null })
    expect(parseEarnRate("  ")).toEqual({ ok: true, value: null })
    expect(parseEarnRate("1.5")).toEqual({ ok: true, value: 1.5 })
    expect(parseEarnRate("0.0001")).toEqual({ ok: true, value: 0.0001 })
    expect(parseEarnRate("1000")).toEqual({ ok: true, value: 1000 })
  })
  it("refuses zero, too big, commas, text and more than four decimals", () => {
    expect(parseEarnRate("0")).toMatchObject({ ok: false, problem: expect.stringMatching(/more than zero/) })
    expect(parseEarnRate("0.0000")).toMatchObject({ ok: false })
    expect(parseEarnRate("1000.01")).toMatchObject({ ok: false, problem: expect.stringMatching(/1000/) })
    for (const t of ["1,5", "abc", "-1", "1.23456", "1e2"]) expect(parseEarnRate(t)).toMatchObject({ ok: false })
  })
})

describe("wording", () => {
  it("explains members, entries and points plainly", () => {
    expect(memberStatusText({ status: "ACTIVE", withdrawReason: null })).toBe("Active member")
    expect(memberStatusText({ status: "WITHDRAWN", withdrawReason: "Asked to leave" })).toBe("Withdrawn: Asked to leave")
    expect(entryText("REVERSE")).toMatch(/Taken back/)
    expect(entryText("REDEEM")).toBe("Spent")
    expect(signedPoints(120)).toBe("+120"); expect(signedPoints(-45)).toBe("−45"); expect(signedPoints(0)).toBe("0")
  })
  it("needs a reason to withdraw, at most 200 characters", () => {
    expect(withdrawProblem(" ")).toMatch(/why/); expect(withdrawProblem("x".repeat(201))).toMatch(/200/); expect(withdrawProblem("Asked to leave")).toBeNull()
  })
  it("raises the alarm only when balances and entries disagree", () => {
    expect(reportTrouble({ outOfBalance: 0 })).toBeNull()
    expect(reportTrouble({ outOfBalance: 3 })).toMatch(/3 member\(s\)/)
  })
})
