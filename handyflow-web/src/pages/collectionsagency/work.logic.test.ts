import { describe, it, expect } from "vitest"
import { groupByReason, emptyMessage, truncationNote, reasonLabel, type WorkItem } from "./work.logic"

const item = (reason: any, id = "a"): WorkItem => ({ accountId: id, clientId: "c", debtorName: "Ann", accountReference: null, balance: 10, reason, detail: "", otherReasons: [], collectorId: null })

describe("work.logic", () => {
  it("groups in order of urgency and drops empty groups", () => {
    const g = groupByReason([item("NO_RECENT_CONTACT", "1"), item("DISPUTE_OPEN", "2"), item("NO_RECENT_CONTACT", "3")])
    expect(g.map(x => x.reason)).toEqual(["DISPUTE_OPEN", "NO_RECENT_CONTACT"])
    expect(g[1].items).toHaveLength(2)
  })
  it("labels reasons in plain words", () => { expect(reasonLabel("PROMISE_BROKEN")).toBe("Broken promise") })
  it("explains a missing collector profile", () => {
    expect(emptyMessage({ items: [], total: 0, truncated: false, mine: true, hasCollectorProfile: false })).toMatch(/not linked to a collector/)
    expect(emptyMessage({ items: [], total: 0, truncated: false, mine: true, hasCollectorProfile: true })).toMatch(/Nothing needs your attention/)
  })
  it("notes truncation only when it happened", () => {
    expect(truncationNote({ items: [item("DISPUTE_OPEN")], total: 600, truncated: true, mine: false, hasCollectorProfile: true })).toMatch(/first 1 of 600/)
    expect(truncationNote({ items: [], total: 0, truncated: false, mine: false, hasCollectorProfile: true })).toBeNull()
  })
})
