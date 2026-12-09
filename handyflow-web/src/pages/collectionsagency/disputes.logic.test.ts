import { describe, it, expect } from "vitest"
import { raiseProblem, resolveProblem, openOne, daysOpen, type Dispute } from "./disputes.logic"

const d = (status: "OPEN" | "RESOLVED"): Dispute => ({ id: status, debtorAccountId: "a", debtorName: "J", accountReference: null, raisedDate: "2026-12-01", raisedVia: "DEBTOR", reason: "x", status, outcome: null, resolutionNote: null, resolvedAt: null })
describe("disputes logic", () => {
  it("needs who raised it and what is disputed", () => {
    expect(raiseProblem("", "x")).toMatch(/who/)
    expect(raiseProblem("DEBTOR", "  ")).toMatch(/disputed/)
    expect(raiseProblem("DEBTOR", "Never bought it")).toBeNull()
  })
  it("needs an outcome and a reason to resolve", () => {
    expect(resolveProblem("", "x")).toMatch(/how/i)
    expect(resolveProblem("DEBT_STANDS", "")).toMatch(/why/i)
    expect(resolveProblem("DEBT_STANDS", "Proof supplied")).toBeNull()
  })
  it("finds the open dispute", () => expect(openOne([d("RESOLVED"), d("OPEN")])?.id).toBe("OPEN"))
  it("counts whole days and never goes negative", () => {
    expect(daysOpen("2026-12-01", new Date("2026-12-09T10:00:00"))).toBe(8)
    expect(daysOpen("2026-12-20", new Date("2026-12-09T10:00:00"))).toBe(0)
  })
})
