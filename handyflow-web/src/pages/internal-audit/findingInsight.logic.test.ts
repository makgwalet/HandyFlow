import { describe, it, expect } from "vitest"
import { canSuggest, categoryLabel, insightToSave, matchText, repeatText, insightEdit, type Insight } from "./findingInsight.logic"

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

import { causeRows, hasAnyInsight, repeatSummaryText } from "./findingInsight.logic"
describe("root-cause summary", () => {
  const s = { rootCauses: [{ category: "PROCESS", findings: 3 }, { category: "PEOPLE", findings: 1 }, { category: "SYSTEM", findings: 3 }], uncategorised: 5, repeatFindings: 2, repeatChains: 1 }
  it("ranks causes with shares", () => {
    expect(causeRows(s)).toEqual([{ category: "PROCESS", findings: 3, pct: 43 }, { category: "SYSTEM", findings: 3, pct: 43 }, { category: "PEOPLE", findings: 1, pct: 14 }])
    expect(causeRows({ ...s, rootCauses: [] })).toEqual([])
  })
  it("knows when there is nothing to show", () => {
    expect(hasAnyInsight({ rootCauses: [], uncategorised: 4, repeatFindings: 0, repeatChains: 0 })).toBe(false)
    expect(hasAnyInsight(s)).toBe(true)
  })
  it("words the repeat line", () => {
    expect(repeatSummaryText({ ...s, repeatFindings: 0 })).toBe("No findings are linked as repeats yet.")
    expect(repeatSummaryText({ ...s, repeatFindings: 1, repeatChains: 1 })).toBe("1 finding repeats an earlier one, across 1 earlier finding.")
    expect(repeatSummaryText(s)).toBe("2 findings repeat an earlier one, across 1 earlier finding.")
  })
  it("sends an edit only when something changed, and lets both be cleared", () => {
    const saved: Insight = { findingId: "f", rootCauseCategory: "PROCESS", repeatOf: { id: "r1", title: "t", engagementName: "e", status: "OPEN" }, timesRepeated: 1 }
    expect(insightEdit(saved, "PROCESS", "r1")).toBeNull()
    expect(insightEdit(saved, "", "")).toEqual({ rootCauseCategory: null, repeatOfFindingId: null })
    expect(insightEdit(saved, "PEOPLE", "r1")).toEqual({ rootCauseCategory: "PEOPLE", repeatOfFindingId: "r1" })
    expect(insightEdit(undefined, "", "")).toBeNull()
    expect(insightEdit(undefined, "SYSTEM", "")).toEqual({ rootCauseCategory: "SYSTEM", repeatOfFindingId: null })
  })
})
