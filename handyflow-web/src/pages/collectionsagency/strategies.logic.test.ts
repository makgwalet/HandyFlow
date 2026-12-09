import { describe, it, expect } from "vitest"
import { emptyStrategy, strategyProblem, strategyRequest, formFromStrategy, segmentText, toDo } from "./strategies.logic"

describe("agency strategies.logic", () => {
  const ok = () => ({ ...emptyStrategy(), name: "Standard" })
  it("accepts a sensible strategy", () => expect(strategyProblem(ok())).toBeNull())
  it("needs a name, a sane order and wait days", () => {
    expect(strategyProblem({ ...ok(), name: " " })).toMatch(/name/)
    expect(strategyProblem({ ...ok(), priority: "0" })).toMatch(/Order/)
    expect(strategyProblem({ ...ok(), quietDays: "31" })).toMatch(/0 to 30/)
  })
  it("checks the bands", () => {
    expect(strategyProblem({ ...ok(), minBalance: "500", maxBalance: "100" })).toMatch(/largest balance/)
    expect(strategyProblem({ ...ok(), minDays: "30", maxDays: "10" })).toMatch(/most days/)
    expect(strategyProblem({ ...ok(), minBalance: "abc" })).toMatch(/smallest balance/)
  })
  it("needs steps on different days", () => {
    expect(strategyProblem({ ...ok(), steps: [] })).toMatch(/at least one/)
    expect(strategyProblem({ ...ok(), steps: [{ afterDays: "7", action: "CALL", instruction: "" }, { afterDays: "7", action: "OTHER", instruction: "" }] })).toMatch(/same|Two steps/)
    expect(strategyProblem({ ...ok(), steps: [{ afterDays: "", action: "CALL", instruction: "" }] })).toMatch(/day count/)
  })
  it("builds a request with steps in day order and blanks as null", () => {
    const r = strategyRequest({ ...ok(), minBalance: "100", steps: [{ afterDays: "30", action: "SEND_DEMAND", instruction: " " }, { afterDays: "7", action: "CALL", instruction: "Ask for a date" }] })
    expect(r.minBalance).toBe(100); expect(r.maxBalance).toBeNull(); expect(r.description).toBeNull()
    expect(r.steps.map(s => s.afterDays)).toEqual([7, 30]); expect(r.steps[1].instruction).toBeNull()
  })
  it("round-trips a saved strategy into the form", () => {
    const f = formFromStrategy({ name: "S", description: null, priority: 5, minBalance: 100, maxBalance: null, minDays: null, maxDays: 60, quietDays: 2, steps: [{ afterDays: 7, action: "CALL", instruction: null }] })
    expect(f.minBalance).toBe("100"); expect(f.maxBalance).toBe(""); expect(f.steps[0].afterDays).toBe("7")
  })
  it("describes who a strategy covers", () => {
    expect(segmentText({ minBalance: null, maxBalance: null, minDays: null, maxDays: null })).toBe("every open account")
    expect(segmentText({ minBalance: 100, maxBalance: null, minDays: 10, maxDays: 30 })).toMatch(/balance from R.*100.*10 to 30 days since placement/)
  })
  it("lists only accounts with a step to do", () => expect(toDo([{ decision: "SUGGEST" }, { decision: "WAIT" }, { decision: "SKIP" }] as any).length).toBe(1))
})
