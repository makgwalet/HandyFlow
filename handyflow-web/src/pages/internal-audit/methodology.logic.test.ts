import { describe, it, expect } from "vitest"
import { byStage, canEditVersion, canPublish, itemProblem, noteProblem, outcomeLabel, progressText, versionProblem, versionStatusLabel, type VersionRow } from "./methodology.logic"

const v = (o: Partial<VersionRow> = {}): VersionRow => ({ id: "v", label: "v1", title: "t", summary: null, status: "DRAFT", requirements: 2, createdBy: null, publishedAt: null, retiredAt: null, ...o })

describe("methodology logic", () => {
  it("only drafts can be edited, and published only with requirements", () => {
    expect(canEditVersion(v())).toBe(true); expect(canEditVersion(v({ status: "PUBLISHED" }))).toBe(false)
    expect(canPublish(v())).toBe(true); expect(canPublish(v({ requirements: 0 }))).toBe(false); expect(canPublish(v({ status: "RETIRED" }))).toBe(false)
  })
  it("labels", () => { expect(versionStatusLabel("RETIRED")).toBe("Retired"); expect(outcomeLabel(null)).toBe("Not recorded"); expect(outcomeLabel("NOT_APPLICABLE")).toBe("Not applicable") })
  it("needs a reason for a deviation or not applicable", () => {
    expect(noteProblem("DONE", "")).toBeNull()
    expect(noteProblem("DEVIATION", "short")).not.toBeNull()
    expect(noteProblem("DEVIATION", "System was down all week")).toBeNull()
    expect(noteProblem("NOT_APPLICABLE", "")).not.toBeNull()
    expect(noteProblem("DONE", "x".repeat(501))).not.toBeNull()
  })
  it("checks versions and items", () => {
    expect(versionProblem("", "t")).not.toBeNull(); expect(versionProblem("v2", "")).not.toBeNull(); expect(versionProblem("v2", "t")).toBeNull()
    expect(itemProblem("", "t")).not.toBeNull(); expect(itemProblem("3.1", " ")).not.toBeNull(); expect(itemProblem("3.1", "t")).toBeNull()
  })
  it("words progress", () => {
    expect(progressText({ total: 0, done: 0, notApplicable: 0, deviations: 0, open: 0, percentRecorded: 0 })).toBe("No requirements.")
    expect(progressText({ total: 5, done: 2, notApplicable: 1, deviations: 1, open: 1, percentRecorded: 80 })).toBe("4 of 5 recorded (2 done, 1 not applicable, 1 deviation)")
  })
  it("groups by stage in audit order", () => {
    const g = byStage([{ stage: "CLOSURE" }, { stage: "PLANNING" }, { stage: "PLANNING" }])
    expect(g.map(x => [x.stage, x.items.length])).toEqual([["PLANNING", 2], ["CLOSURE", 1]])
  })
})
