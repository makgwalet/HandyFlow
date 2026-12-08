import { describe, expect, it } from "vitest"
import { cellState, createProblem, flagText, isDraft, orderAreas, statusLabel, summaryText, yearsOf, type AreaRow, type StrategyDetail, type StrategyRow } from "./strategy.logic"

const area = (name: string, flags: string[] = [], strategyYears: number[] = [], plannedYears: number[] = []): AreaRow => ({ universeEntryId: name, name, risk: "LOW", strategyYears, plannedYears, flags })
const detail = (h: number, m: number): StrategyDetail => ({ strategy: { id: "s", name: "S", startYear: 2026, endYear: 2028, objectives: null, status: "DRAFT", approvedBy: null, approvedAt: null }, areas: [], summary: { areas: 0, highRiskNotInStrategy: h, missedYears: m }, notice: "" })

describe("strategy", () => {
  it("lists the years", () => { expect(yearsOf({ startYear: 2026, endYear: 2028 })).toEqual([2026, 2027, 2028]) })
  it("checks a new strategy", () => {
    expect(createProblem("Three year plan", 2026, 2028)).toBeNull()
    expect(createProblem("ab", 2026, 2028)).not.toBeNull()
    expect(createProblem("Backwards", 2028, 2026)).not.toBeNull()
    expect(createProblem("Six years", 2026, 2031)).not.toBeNull()
    expect(createProblem("Five years", 2026, 2030)).toBeNull()
    expect(createProblem("Early", 1999, 2001)).not.toBeNull()
    expect(createProblem("Fraction", 2026.5, 2028)).not.toBeNull()
  })
  it("tells draft from approved", () => {
    expect(isDraft({ status: "DRAFT" } as StrategyRow)).toBe(true)
    expect(isDraft({ status: "APPROVED" } as StrategyRow)).toBe(false)
    expect(statusLabel("APPROVED")).toBe("Approved")
  })
  it("reads a grid cell", () => {
    expect(cellState(area("a", [], [2026], [2027]), 2026)).toEqual({ inStrategy: true, planned: false })
    expect(cellState(area("a", [], [2026], [2027]), 2027)).toEqual({ inStrategy: false, planned: true })
  })
  it("words flags and the summary", () => {
    expect(flagText("NOT_IN_STRATEGY")).toContain("high")
    expect(summaryText(detail(0, 0))).toContain("Nothing to look at")
    expect(summaryText(detail(1, 2))).toBe("1 high rated area is in no year; 2 areas have a missed year.")
    expect(summaryText(detail(3, 0))).toBe("3 high rated areas are in no year.")
  })
  it("puts flagged areas first", () => {
    expect(orderAreas([area("b"), area("c", ["MISSED_YEAR"]), area("a"), area("d", ["NOT_IN_STRATEGY", "MISSED_YEAR"])]).map(a => a.name)).toEqual(["d", "c", "a", "b"])
  })
})
