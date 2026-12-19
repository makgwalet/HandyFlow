import { describe, expect, it } from "vitest"
import { SEARCH_LIMIT, cutNote, findClients, openCounts, overviewLine, searchHint } from "./client360.logic"

const c = (id: string, clientName: string, contactName: string | null = null, active = true) => ({ id, clientName, contactName, active })
const none = { policies: [], quoteRequests: [], claims: [], complaints: [], fees: [] }

describe("finding a client", () => {
  const all = [c("1", "Zulu Transport"), c("2", "Acme Freight", "Thandi Dlamini"), c("3", "Acme Old", null, false), c("4", "Beta Farms", "Sam Acme")]
  it("needs at least two letters", () => {
    expect(findClients(all, "")).toEqual([])
    expect(findClients(all, " a ")).toEqual([])
    expect(findClients(all, "ac").length).toBe(3)
  })
  it("matches name or contact, all words, any case and order", () => {
    expect(findClients(all, "THANDI acme").map(x => x.id)).toEqual(["2"])
    expect(findClients(all, "freight acme").map(x => x.id)).toEqual(["2"])
    expect(findClients(all, "nobody")).toEqual([])
  })
  it("puts active clients first, then by name", () => {
    expect(findClients(all, "acme").map(x => x.id)).toEqual(["2", "4", "3"])
  })
  it("returns at most twenty", () => {
    const many = Array.from({ length: 30 }, (_, i) => c(String(i), `Client ${String(i).padStart(2, "0")}`))
    expect(findClients(many, "client").length).toBe(SEARCH_LIMIT)
    expect(SEARCH_LIMIT).toBe(20)
  })
  it("words the hint", () => {
    expect(searchHint("a", 0)).toBe("Type at least 2 letters of a client or contact name.")
    expect(searchHint("ab", 0)).toBe("No client you can see matches that.")
    expect(searchHint("ab", 1)).toBe("1 client found.")
    expect(searchHint("ab", 3)).toBe("3 clients found.")
    expect(searchHint("ab", 20)).toBe("Showing the first 20. Type more to narrow it down.")
  })
})

describe("what is open", () => {
  it("counts only what is not finished", () => {
    const o = {
      ...none,
      quoteRequests: [{ status: "RECEIVED" }, { status: "ACCEPTED" }, { status: "DECLINED" }, { status: "EXPIRED" }, { status: "REQUESTED" }],
      claims: [{ status: "REPORTED" }, { status: "SETTLED" }, { status: "REJECTED" }, { status: "CLOSED" }, { status: "ASSESSMENT" }],
      complaints: [{ status: "RECEIVED" }, { status: "INVESTIGATING" }, { status: "RESOLVED" }, { status: "CLOSED" }],
      fees: [{ status: "CHARGED" }, { status: "PAID" }, { status: "WAIVED" }],
    }
    expect(openCounts(o)).toEqual({ quotes: 2, claims: 2, complaints: 2, fees: 1 })
  })
  it("says so when nothing is open", () => {
    expect(overviewLine(none)).toBe("Nothing open among the latest records.")
  })
  it("words singular and plural and skips zeros", () => {
    expect(overviewLine({ ...none, quoteRequests: [{ status: "REQUESTED" }], claims: [{ status: "REPORTED" }], complaints: [{ status: "RECEIVED" }], fees: [{ status: "CHARGED" }] }))
      .toBe("Open among the latest records: 1 quote request, 1 open claim, 1 open complaint, 1 unpaid fee.")
    expect(overviewLine({ ...none, claims: [{ status: "REPORTED" }, { status: "SENT" }], fees: [{ status: "CHARGED" }, { status: "CHARGED" }] }))
      .toBe("Open among the latest records: 2 open claims, 2 unpaid fees.")
  })
  it("notes when a list is cut", () => {
    expect(cutNote(9, 10, "claims")).toBe("")
    expect(cutNote(10, 10, "claims")).toBe("Showing the latest 10 claims. Older ones are on their own screens.")
  })
})
