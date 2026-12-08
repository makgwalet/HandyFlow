import { describe, it, expect } from "vitest"
import { limitInputProblem, meterPct, meterStatusLabel, meterNeedsAttention, nextStep, progressLine, setupComplete, type SetupView } from "./setup.logic"

const view = (next: string | null): SetupView => ({
  steps: [{ key: "A", title: "a", why: "", section: "universe", required: true, done: true, detail: "" }, { key: "B", title: "b", why: "", section: "risks", required: true, done: false, detail: "" }],
  progress: { required: 2, requiredDone: 1, optional: 0, optionalDone: 0, percent: 50, nextKey: next },
})
describe("setup logic", () => {
  it("knows when setup is complete and words progress", () => {
    expect(setupComplete(view("B").progress)).toBe(false)
    expect(setupComplete({ ...view(null).progress, requiredDone: 2 })).toBe(true)
    expect(progressLine(view("B").progress)).toBe("1 of 2 required steps done")
  })
  it("finds the next step", () => { expect(nextStep(view("B"))?.key).toBe("B"); expect(nextStep(view(null))).toBeNull() })
  it("labels meters", () => {
    expect(meterStatusLabel("NEAR")).toBe("Near the limit"); expect(meterStatusLabel("X")).toBe("X")
    expect(meterNeedsAttention("OVER")).toBe(true); expect(meterNeedsAttention("OK")).toBe(false)
    expect(meterPct({ key: "k", label: "l", used: 50, softLimit: 100, status: "OK" })).toBe(50)
    expect(meterPct({ key: "k", label: "l", used: 150, softLimit: 100, status: "OVER" })).toBe(100)
    expect(meterPct({ key: "k", label: "l", used: 5, softLimit: null, status: "NO_LIMIT" })).toBe(0)
  })
  it("checks limit input", () => {
    expect(limitInputProblem("")).toBeNull(); expect(limitInputProblem("25")).toBeNull()
    expect(limitInputProblem("0")).not.toBeNull(); expect(limitInputProblem("2.5")).not.toBeNull(); expect(limitInputProblem("abc")).not.toBeNull(); expect(limitInputProblem("1000001")).not.toBeNull()
  })
})
