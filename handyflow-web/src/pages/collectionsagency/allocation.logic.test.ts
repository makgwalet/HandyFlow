import { describe, it, expect } from "vitest"
import { incoming, summarySentence, excludedNames, type AllocPreview } from "./allocation.logic"

const p = (o: Partial<AllocPreview> = {}): AllocPreview => ({
  rows: [{ accountId: "1", debtorName: "A", accountReference: null, balance: 10, collectorId: "c2", collectorName: "Ben" }, { accountId: "2", debtorName: "B", accountReference: null, balance: 5, collectorId: "c2", collectorName: "Ben" }],
  collectors: [{ id: "c1", name: "Amy", openAccounts: 4, openBalance: 100, eligible: true }, { id: "c2", name: "Ben", openAccounts: 1, openBalance: 10, eligible: true }, { id: "c3", name: "Cy", openAccounts: 0, openBalance: 0, eligible: false }],
  unassigned: 2, truncated: false, problem: null, ...o })

describe("allocation.logic", () => {
  it("counts what each eligible collector would receive", () => {
    expect(incoming(p())).toEqual([{ id: "c1", name: "Amy", before: 4, add: 0, after: 4 }, { id: "c2", name: "Ben", before: 1, add: 2, after: 3 }])
  })
  it("lists excluded collectors", () => { expect(excludedNames(p())).toEqual(["Cy"]) })
  it("describes the situation", () => {
    expect(summarySentence(p())).toMatch(/2 accounts have no collector\. 2 are proposed/)
    expect(summarySentence(p({ unassigned: 0, rows: [] }))).toMatch(/already has a collector/)
    expect(summarySentence(p({ problem: "No collector." }))).toBe("No collector.")
    expect(summarySentence(p({ truncated: true }))).toMatch(/apply again/)
  })
})
