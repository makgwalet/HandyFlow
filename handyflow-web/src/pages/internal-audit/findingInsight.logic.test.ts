import { describe, it, expect } from "vitest"
import { canSuggest, categoryLabel, insightToSave, matchText, repeatText, type Insight } from "./findingInsight.logic"

describe("finding insight logic", () => {
  it("waits for a longer title before suggesting", () => { expect(canSuggest("  short ")).toBe(false); expect(canSuggest("Purchase approvals")).toBe(true) })
  it("labels categories", () => { expect(categoryLabel("PROCESS")).toBe("Process"); expect(categoryLabel(null)).toBe("Not set") })
  it("describes a repeat", () => {
    const base: Insight = { findingId: "f", rootCauseCategory: null, repeatOf: null, timesRepeated: 0 }
    expect(repeatText(undefined)).toBeNull()
    expect(repeatText(base)).toBeNull()
    expect(repeatText({ ...base, repeatOf: { id: "a", title: "T", engagementName: "E1", status: "OPEN" }, timesRepeated: 1 })).toBe('Repeats "T" (E1)')
    expect(repeatText({ ...base, repeatOf: { id: "a", title: "T", engagementName: "E1", status: "OPEN" }, timesRepeated: 2 })).toBe('Repeats "T" (E1), raised 3 times in a row')
  })
  it("saves only what was chosen", () => {
    expect(insightToSave("", "")).toBeNull()
    expect(insightToSave("PEOPLE", "")).toEqual({ rootCauseCategory: "PEOPLE", repeatOfFindingId: null })
    expect(insightToSave("", "x")).toEqual({ rootCauseCategory: null, repeatOfFindingId: "x" })
  })
  it("words a match", () => {
    expect(matchText({ id: "a", title: "t", engagementName: "e", status: "OPEN", sameArea: true, score: 0.62 })).toBe("62% match, same audit area")
    expect(matchText({ id: "a", title: "t", engagementName: "e", status: "OPEN", sameArea: false, score: 0.5 })).toBe("50% match")
  })
})
