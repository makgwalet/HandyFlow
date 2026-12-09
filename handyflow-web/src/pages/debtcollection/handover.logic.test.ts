import { describe, it, expect } from "vitest"
import { availableActions, reasonProblem, noteProblem, draftProblem, summariseFindings, isOpenHandover } from "./handover.logic"

describe("handover.logic", () => {
  it("shows actions by status and permission", () => {
    expect(availableActions("DRAFT", true, false)).toEqual(["prescription", "readiness", "submit", "cancel"])
    expect(availableActions("DRAFT", false, false)).toEqual([])
    expect(availableActions("IN_REVIEW", true, false)).toEqual(["cancel"])
    expect(availableActions("IN_REVIEW", true, true)).toEqual(["approve", "return", "cancel"])
    expect(availableActions("APPROVED", true, true)).toEqual(["transfer", "return", "cancel"])
    expect(availableActions("TRANSFERRED", true, true)).toEqual([])
    expect(availableActions("CANCELLED", true, true)).toEqual([])
  })
  it("validates text fields", () => {
    expect(reasonProblem(" ")).not.toBeNull()
    expect(reasonProblem("x")).toBeNull()
    expect(noteProblem("")).not.toBeNull()
    expect(draftProblem("")).not.toBeNull()
    expect(draftProblem("UNKNOWN")).toBeNull()
    expect(isOpenHandover("APPROVED")).toBe(true)
    expect(isOpenHandover("TRANSFERRED")).toBe(false)
  })
  it("summarises findings", () => {
    expect(summariseFindings([])).toEqual({ blocking: 0, warnings: 0, ready: true })
    expect(summariseFindings([{ severity: "WARNING" }, { severity: "BLOCKING" }, { severity: "BLOCKING" }])).toEqual({ blocking: 2, warnings: 1, ready: false })
  })
})
