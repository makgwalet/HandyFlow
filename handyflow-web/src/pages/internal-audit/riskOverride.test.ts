import { describe, it, expect } from "vitest"
import { requestProblem, needsSecondPerson, canDecide, isRequester, requestLine } from "./riskOverride.logic"

const reason = "Payroll system was migrated in the second quarter"

describe("risk override request helpers", () => {
  it("checks the request like the server", () => {
    expect(requestProblem("MEDIUM", "HIGH", reason)).toBeNull()
    expect(requestProblem("MEDIUM", "", reason)).not.toBeNull()
    expect(requestProblem("MEDIUM", "SEVERE", reason)).not.toBeNull()
    expect(requestProblem("MEDIUM", "MEDIUM", reason)).toContain("already rated MEDIUM")
    expect(requestProblem("LOW", "HIGH", "short")).not.toBeNull()
    expect(requestProblem("LOW", "HIGH", "x".repeat(501))).not.toBeNull()
    expect(requestProblem("LOW", "HIGH", "  " + "x".repeat(10) + "  ")).toBeNull()
  })
  it("recognises the refusal that means a second person is needed", () => {
    expect(needsSecondPerson("SECOND_PERSON_REQUIRED")).toBe(true)
    expect(needsSecondPerson("OVERRIDE_REASON_REQUIRED")).toBe(false)
    expect(needsSecondPerson(undefined)).toBe(false)
  })
  it("shows approve to administrators and plan approvers only", () => {
    expect(canDecide(true, false)).toBe(true)
    expect(canDecide(false, true)).toBe(true)
    expect(canDecide(false, false)).toBe(false)
  })
  it("knows who asked", () => {
    expect(isRequester({ requestedBy: "u1" }, "u1")).toBe(true)
    expect(isRequester({ requestedBy: "u1" }, "u2")).toBe(false)
    expect(isRequester({ requestedBy: "u1" }, null)).toBe(false)
  })
  it("describes a request on one line", () => {
    expect(requestLine({ areaName: "Payroll", fromRisk: "MEDIUM", requestedRisk: "HIGH" })).toBe("Payroll: MEDIUM to HIGH")
  })
})
