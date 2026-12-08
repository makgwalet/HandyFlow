import { describe, it, expect } from "vitest"
import { reasonRequired, reasonProblem, canRemoveEntry, isClosed, changeLabel, entryChangeBody } from "./planChange.logic"

describe("plan change helpers", () => {
  it("needs a reason once the plan is not a draft", () => {
    expect(reasonRequired("DRAFT")).toBe(false)
    expect(reasonRequired("APPROVED")).toBe(true)
    expect(reasonRequired("ACTIVE")).toBe(true)
  })
  it("checks the reason length like the server", () => {
    expect(reasonProblem("DRAFT", "")).toBeNull()
    expect(reasonProblem("APPROVED", "")).not.toBeNull()
    expect(reasonProblem("APPROVED", "too short")).not.toBeNull()
    expect(reasonProblem("APPROVED", "x".repeat(301))).not.toBeNull()
    expect(reasonProblem("APPROVED", "  Board asked for it earlier  ")).toBeNull()
  })
  it("only lets a draft lose entries, and a closed plan nothing", () => {
    expect(canRemoveEntry("DRAFT")).toBe(true)
    expect(canRemoveEntry("APPROVED")).toBe(false)
    expect(isClosed("CLOSED")).toBe(true)
    expect(isClosed("ACTIVE")).toBe(false)
  })
  it("labels change types and falls back to the raw type", () => {
    expect(changeLabel("PLAN_APPROVED")).toBe("Plan approved")
    expect(changeLabel("SOMETHING_NEW")).toBe("SOMETHING_NEW")
  })
  it("builds the change body with blanks as null", () => {
    expect(entryChangeBody({ plannedQuarter: "3", rationale: "  ", status: "DEFERRED", reason: " Capacity " }))
      .toEqual({ plannedQuarter: 3, rationale: null, status: "DEFERRED", reason: "Capacity" })
    expect(entryChangeBody({ plannedQuarter: "", rationale: "r", status: "PLANNED", reason: "" }).plannedQuarter).toBeNull()
  })
})

import { changesNeedRequest, changeRequestBody, requestLine, versionLabel } from "./planChange.logic"

describe("approved plan change requests", () => {
  it("sends changes to approved and active plans through a request", () => {
    expect(changesNeedRequest("DRAFT")).toBe(false)
    expect(changesNeedRequest("APPROVED")).toBe(true)
    expect(changesNeedRequest("ACTIVE")).toBe(true)
    expect(changesNeedRequest("CLOSED")).toBe(false)
  })
  it("builds the body for a change and for an addition", () => {
    const change = changeRequestBody("CHANGE_ENTRY", { entryId: "e1", plannedQuarter: 3, rationale: " ", status: "DEFERRED", reason: " Moved for migration " })
    expect(change).toEqual({ changeType: "CHANGE_ENTRY", entryId: "e1", universeEntryId: null, plannedQuarter: 3, rationale: null, status: "DEFERRED", reason: "Moved for migration" })
    const add = changeRequestBody("ADD_ENTRY", { universeEntryId: "u1", plannedQuarter: "", rationale: "New rule", reason: "Regulator asked for it" })
    expect(add.plannedQuarter).toBeNull(); expect(add.entryId).toBeNull(); expect(add.universeEntryId).toBe("u1"); expect(add.status).toBeNull()
  })
  it("labels requests and versions", () => {
    expect(requestLine({ areaName: "Payroll", changeType: "CHANGE_ENTRY", summary: "quarter: 2 → 3" })).toBe("Payroll: change (quarter: 2 → 3)")
    expect(requestLine({ areaName: "Treasury", changeType: "ADD_ENTRY", summary: "add to the plan for quarter 4" })).toBe("Treasury: add to the plan for quarter 4")
    expect(versionLabel({ version: 1, source: "APPROVAL" })).toBe("Version 1 · as approved")
    expect(versionLabel({ version: 2, source: "CHANGE" })).toBe("Version 2 · after a change")
  })
})
