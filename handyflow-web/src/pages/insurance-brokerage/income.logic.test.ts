import { describe, expect, it } from "vitest"
import { COLUMNS, amountOf, defaultRange, emptyLine, rangeProblem, receivedLine, rowLabel } from "./income.logic"

describe("range", () => {
  it("needs both dates in order", () => {
    expect(rangeProblem("2026-01-01", "2026-12-19")).toBeNull()
    expect(rangeProblem("2026-01-01", "2026-01-01")).toBeNull()
    expect(rangeProblem("", "2026-01-01")).toBe("Choose the dates to report on")
    expect(rangeProblem("2026-01-01", "")).toBe("Choose the dates to report on")
    expect(rangeProblem("2026-01-02", "2026-01-01")).toBe("The end date cannot be before the start date")
  })
  it("allows up to ten years", () => {
    expect(rangeProblem("2016-12-20", "2026-12-19")).toBeNull()
    expect(rangeProblem("2016-01-01", "2026-12-19")).toBe("Choose a range of ten years or less")
  })
  it("draws the ten-year line exactly", () => {
    const back = (n: number) => new Date(Date.parse("2026-12-19") - n * 86400000).toISOString().slice(0, 10)
    expect(rangeProblem(back(3659), "2026-12-19")).toBeNull()
    expect(rangeProblem(back(3660), "2026-12-19")).toBe("Choose a range of ten years or less")
  })
  it("starts the default range on 1 January", () => {
    expect(defaultRange("2026-12-19")).toEqual({ from: "2026-01-01", to: "2026-12-19" })
  })
})

describe("labels and amounts", () => {
  const people = [{ id: "u1", name: "Sam Dube" }]
  it("labels each group", () => {
    expect(rowLabel("byClient", { id: "c1", name: "Acme" }, people)).toBe("Acme")
    expect(rowLabel("byClient", { id: "c1", name: null }, people)).toBe("Unknown")
    expect(rowLabel("byInsurer", { id: "i1", name: "Alpha" }, people)).toBe("Alpha")
    expect(rowLabel("byAdviser", { id: "u1", name: null }, people)).toBe("Sam Dube")
    expect(rowLabel("byAdviser", { id: "u9", name: null }, people)).toBe("Another user")
  })
  it("says what a missing id means", () => {
    expect(rowLabel("byClient", { id: null, name: null }, people)).toBe("No client")
    expect(rowLabel("byInsurer", { id: null, name: null }, people)).toBe("No insurer (not tied to a policy)")
    expect(rowLabel("byAdviser", { id: null, name: null }, people)).toBe("No adviser set")
  })
  it("reads an amount safely", () => {
    expect(amountOf({ FEE_PAID: 12.5 }, "FEE_PAID")).toBe(12.5)
    expect(amountOf({}, "FEE_PAID")).toBe(0)
    expect(amountOf(undefined, "FEE_PAID")).toBe(0)
    expect(amountOf({ FEE_PAID: NaN }, "FEE_PAID")).toBe(0)
  })
  it("shows no cost, profit or margin column", () => {
    expect(COLUMNS.map(c => c[0])).toEqual(["INSURER_COMMISSION", "CLIENT_COMMISSION_PAID", "FEE_CHARGED", "FEE_PAID", "FEE_WAIVED", "CLAWBACK", "EXPECTED", "EXPECTED_RECEIVED"])
    expect(COLUMNS.map(c => c[1])).toEqual(["Insurer commission", "Commission paid by clients", "Fees charged", "Fees paid", "Fees waived", "Clawbacks", "Expected commission", "Matched to expected"])
    expect(COLUMNS.some(c => /profit|margin|cost/i.test(c[1]))).toBe(false)
  })
})

describe("expected against matched", () => {
  it("words the gap", () => {
    expect(receivedLine({})).toBe("No expected commission in this range.")
    expect(receivedLine({ EXPECTED: 1500, EXPECTED_RECEIVED: 400 })).toBe("1100.00 of the expected commission has not been matched to a statement yet.")
    expect(receivedLine({ EXPECTED: 100, EXPECTED_RECEIVED: 150.5 })).toBe("50.50 more was matched than was expected.")
    expect(receivedLine({ EXPECTED: 100.5, EXPECTED_RECEIVED: 100 })).toBe("0.50 of the expected commission has not been matched to a statement yet.")
    expect(receivedLine({ EXPECTED: 100, EXPECTED_RECEIVED: 100 })).toBe("All expected commission has been matched.")
    expect(receivedLine({ EXPECTED_RECEIVED: 10 })).toBe("10.00 more was matched than was expected.")
    expect(receivedLine({ EXPECTED: 100, EXPECTED_RECEIVED: 100.5 })).toBe("0.50 more was matched than was expected.")
  })
  it("words an empty report", () => {
    expect(emptyLine([])).toBe("Nothing was recorded in this range.")
    expect(emptyLine([{ id: "a", name: "A", totals: {}, notYetReceived: 0 }])).toBe("")
  })
})

import { GROUPS as G2, rowLabel as rl2 } from "./income.logic"
describe("income by branch", () => {
  it("offers a branch grouping and labels a row with no branch", () => {
    expect(G2.map(g => g[0])).toContain("byBranch")
    expect(rl2("byBranch", { id: null, name: null }, [])).toBe("No branch set")
    expect(rl2("byBranch", { id: "b1", name: "Pretoria" }, [])).toBe("Pretoria")
    expect(rl2("byClient", { id: null, name: null }, [])).toBe("No client")
  })
})
