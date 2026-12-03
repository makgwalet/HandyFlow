import { describe, expect, it } from "vitest"
import { moveDraftProblem, MOVE_LABEL, reasonNeeded, STAGE_LABEL } from "./lifecycle.logic"

describe("lifecycle logic", () => {
  it("needs no reason to start onboarding or to finish a clean onboarding", () => {
    expect(reasonNeeded("ACTIVE", "ONBOARDING")).toBe(false)
    expect(reasonNeeded("ONBOARDING", "ACTIVE")).toBe(false)
    expect(reasonNeeded("ACTIVE", "PAUSED")).toBe(true)
    expect(reasonNeeded("CLOSED", "ACTIVE")).toBe(true)
  })
  it("asks for a real reason", () => {
    expect(moveDraftProblem("ACTIVE", "PAUSED", "short", [], false, false)).not.toBeNull()
    expect(moveDraftProblem("ACTIVE", "PAUSED", "Seasonal client, back in March", [], false, false)).toBeNull()
    expect(moveDraftProblem("ONBOARDING", "ACTIVE", "", [], false, false)).toBeNull()
  })
  it("stops a move that is not ready unless a partner overrides with a reason", () => {
    const b = ["FICA is not complete."]
    expect(moveDraftProblem("ONBOARDING", "ACTIVE", "", b, false, true)).not.toBeNull()
    expect(moveDraftProblem("ONBOARDING", "ACTIVE", "Documents arriving Monday", b, true, false)).not.toBeNull()
    expect(moveDraftProblem("ONBOARDING", "ACTIVE", "", b, true, true)).not.toBeNull()
    expect(moveDraftProblem("ONBOARDING", "ACTIVE", "Documents arriving Monday", b, true, true)).toBeNull()
  })
  it("has a label for every stage and move", () => {
    for (const s of ["ONBOARDING", "ACTIVE", "PAUSED", "OFFBOARDING", "CLOSED"]) { expect(STAGE_LABEL[s]).toBeTruthy(); expect(MOVE_LABEL[s]).toBeTruthy() }
  })
})
