import { describe, expect, it } from "vitest"
import { readFileSync } from "node:fs"
import { MAX_ADVISERS, emptyLine, evenShares, linesFromRows, splitProblem, splitRequest, splitSummary, splitTotal } from "./splits.logic"

const L = (id: string, p: number | null) => ({ adviserUserId: id, percent: p })

describe("split rules", () => {
  it("no lines removes the split and is fine", () => expect(splitProblem([])).toBeNull())
  it("accepts shares that add up to 100", () => expect(splitProblem([L("a", 60), L("b", 40)])).toBeNull())
  it("needs at least two advisers", () => expect(splitProblem([L("a", 100)])).toContain("at least two"))
  it("allows at most five", () => {
    const six = ["a", "b", "c", "d", "e", "f"].map((x, i) => L(x, i < 4 ? 20 : 10))
    expect(MAX_ADVISERS).toBe(5)
    expect(splitProblem(six)).toContain("at most 5")
    expect(splitProblem(["a", "b", "c", "d", "e"].map(x => L(x, 20)))).toBeNull()
  })
  it("needs an adviser on every line and each only once", () => {
    expect(splitProblem([L("", 50), L("b", 50)])).toContain("Choose an adviser")
    expect(splitProblem([L("a", 50), L("a", 50)])).toContain("only once")
  })
  it("needs whole percents from 1 to 100", () => {
    expect(splitProblem([L("a", 0), L("b", 100)])).toContain("1 to 100")
    expect(splitProblem([L("a", 50.5), L("b", 49.5)])).toContain("whole percent")
    expect(splitProblem([L("a", null), L("b", 100)])).toContain("whole percent")
    expect(splitProblem([L("a", 101), L("b", -1)])).toContain("1 to 100")
  })
  it("says what the shares add up to", () => {
    expect(splitProblem([L("a", 60), L("b", 30)])).toBe("The shares must add up to 100 (they add up to 90).")
    expect(splitTotal([L("a", 60), L("b", null)])).toBe(60)
  })
})

describe("split helpers", () => {
  it("shares evenly in whole percents that add up to 100, the first adviser taking the rest", () => {
    expect(evenShares(2)).toEqual([50, 50])
    expect(evenShares(3)).toEqual([34, 33, 33])
    expect(evenShares(5)).toEqual([20, 20, 20, 20, 20])
    expect(evenShares(0)).toEqual([])
    for (let n = 1; n <= 5; n++) expect(evenShares(n).reduce((a, b) => a + b, 0)).toBe(100)
  })
  it("builds the request, and an empty one removes the split", () => {
    expect(splitRequest([L("a", 70), L("b", 30)])).toEqual({ shares: [{ adviserUserId: "a", percent: 70 }, { adviserUserId: "b", percent: 30 }] })
    expect(splitRequest([])).toEqual({ shares: [] })
  })
  it("reads saved rows back into lines", () => expect(linesFromRows([{ adviserUserId: "a", adviserName: "Thandi", percent: 60 }])).toEqual([L("a", 60)]))
  it("starts a new line blank", () => expect(emptyLine()).toEqual({ adviserUserId: "", percent: null }))
  it("summarises a split by name and says who gets an unsplit policy", () => {
    expect(splitSummary([{ adviserUserId: "a", adviserName: "Thandi M", percent: 60 }, { adviserUserId: "b", adviserName: null, percent: 40 }])).toBe("Thandi M 60% · Another user 40%")
    expect(splitSummary([], "Sipho K")).toBe("Not split: credited to Sipho K, the client's adviser")
    expect(splitSummary([])).toBe("Not split: credited to the client's adviser")
  })
})

describe("the split panel", () => {
  const panel = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/SplitPanel.tsx`, "utf8")
  const tab = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/PoliciesTab.tsx`, "utf8")
  it("only offers Change to admins and saves with PUT to the splits path", () => {
    expect(panel).toContain('usePermissions(["INSURANCEBROKERAGE_ADMIN"])')
    expect(panel).toMatch(/isAdmin &&[^\n]*Change/)
    expect(panel).toContain("apiClient.put(`${P}/${policyId}/splits`")
  })
  it("blocks saving while the lines have a problem", () => expect(panel).toContain("disabled={!!problem"))
  it("shows the note that this changes only the report", () => expect(panel).toContain("SPLIT_NOTE"))
  it("is shown on the policy detail", () => expect(tab).toContain("<SplitPanel"))
  it("shows the names the server sends, so a person without the user list still sees them", () => expect(panel).toContain("splitSummary(rows.data ?? [])"))
})

import { BACKDATE_NOTE, BEGINNING, SPLIT_NOTE, isBackdated, startProblem, todayIso, versionLabel } from "./splits.logic"

describe("split start dates", () => {
  const panel = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/SplitPanel.tsx`, "utf8")
  it("sends the date only when given", () => {
    expect(splitRequest([], "2026-07-01")).toEqual({ shares: [], effectiveFrom: "2026-07-01" })
    expect("effectiveFrom" in splitRequest([])).toBe(false)
  })
  it("checks the date like the server", () => {
    expect(startProblem("2026-07-01")).toBeNull()
    expect(startProblem("2000-01-01")).toBeNull()
    expect(startProblem("2100-12-31")).toBeNull()
    expect(startProblem("1999-12-31")).not.toBeNull()
    expect(startProblem("2101-01-01")).not.toBeNull()
    expect(startProblem("")).not.toBeNull()
    expect(startProblem("2026-7-1")).not.toBeNull()
  })
  it("knows a past date is a backdate", () => {
    expect(isBackdated("2026-12-22", "2026-12-23")).toBe(true)
    expect(isBackdated("2026-12-23", "2026-12-23")).toBe(false)
    expect(isBackdated("2027-01-01", "2026-12-23")).toBe(false)
    expect(todayIso(new Date(2026, 11, 3))).toBe("2026-12-03")
  })
  it("words each version", () => {
    expect(versionLabel({ from: BEGINNING, lines: [{ adviserUserId: "a", adviserName: "Thandi", percent: 60 }, { adviserUserId: "b", adviserName: null, percent: 40 }] })).toBe("From the beginning: Thandi 60% · Another user 40%")
    expect(versionLabel({ from: "2026-07-01", lines: [] })).toBe("From 2026-07-01: Not split (client's adviser)")
  })
  it("says earlier months are left alone, and a backdate restates", () => {
    expect(SPLIT_NOTE).toMatch(/earlier months as they were/)
    expect(BACKDATE_NOTE).toMatch(/restated/)
  })
  it("screens: the dialog sends the date and warns on a backdate; admins can remove a version", () => {
    expect(panel).toMatch(/splitRequest\(lines, from\)/)
    expect(panel).toMatch(/isBackdated\(from\) &&/)
    expect(panel).toMatch(/\{isAdmin && <> <Btn small[\s\S]*?drop\.mutate\(v\.from\)/)
    expect(panel).toMatch(/\/splits\/versions/)
  })
})
