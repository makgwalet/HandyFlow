import { describe, it, expect } from "vitest"
import { canAskToStart, declarationProblem, declarationText, movesFrom, reasonProblem, statusLabel, waiting, type LifecycleView } from "./lifecycle.logic"

const view = (o: Partial<LifecycleView> = {}): LifecycleView => ({ engagementId: "e", name: "n", status: "PLANNING", notReady: [], team: [], conflicts: 0, startRequest: null, issuedReport: false, ...o })

describe("lifecycle logic", () => {
  it("labels statuses", () => { expect(statusLabel("FIELDWORK")).toBe("Fieldwork"); expect(statusLabel("X")).toBe("X") })
  it("describes a declaration", () => {
    const base = { userId: "u", name: "Ann", role: "AUDITOR", declaredAt: null }
    expect(declarationText({ ...base, hasConflict: null, description: null })).toBe("Has not declared")
    expect(declarationText({ ...base, hasConflict: false, description: null })).toBe("No conflict")
    expect(declarationText({ ...base, hasConflict: true, description: "Was payroll manager" })).toBe("Conflict: Was payroll manager")
  })
  it("a conflict needs a description", () => {
    expect(declarationProblem(false, "")).toBeNull()
    expect(declarationProblem(true, "short")).not.toBeNull()
    expect(declarationProblem(true, "I audited this last year")).toBeNull()
  })
  it("asking to start only in planning with nothing waiting", () => {
    expect(canAskToStart(view())).toBe(true)
    expect(canAskToStart(view({ status: "FIELDWORK" }))).toBe(false)
    const pending = { id: "r", note: null, requestedBy: "u", requestedAt: "", status: "PENDING", decidedBy: null, decidedAt: null, decisionNote: null, separationWaived: false, conflictsAccepted: false }
    expect(canAskToStart(view({ startRequest: pending }))).toBe(false)
    expect(waiting(view({ startRequest: pending }))?.id).toBe("r")
    expect(waiting(view({ startRequest: { ...pending, status: "APPROVED" } }))).toBeNull()
  })
  it("moves follow the lifecycle", () => {
    expect(movesFrom(view())).toEqual([])
    expect(movesFrom(view({ status: "FIELDWORK" })).map(m => m.to)).toEqual(["REPORTING"])
    const rep = movesFrom(view({ status: "REPORTING" }))
    expect(rep.map(m => m.to)).toEqual(["CLOSED", "FIELDWORK"])
    expect(rep[0].needsReason).toBe(true)
    expect(movesFrom(view({ status: "REPORTING", issuedReport: true }))[0].needsReason).toBe(false)
    expect(movesFrom(view({ status: "CLOSED" }))).toEqual([])
  })
  it("checks reasons", () => { expect(reasonProblem("short")).not.toBeNull(); expect(reasonProblem("A proper reason here")).toBeNull() })
})
