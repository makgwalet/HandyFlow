import { describe, expect, it } from "vitest"
import { differenceLabel, lineProblem, statementProblem } from "./statements.logic"

describe("statement entry", () => {
  const ok = { insurerId: "i1", reference: "STM-1", date: "2026-12-01" }
  it("accepts a normal statement", () => expect(statementProblem(ok)).toBeNull())
  it("needs an insurer, a reference and a date", () => {
    expect(statementProblem({ ...ok, insurerId: "" })).not.toBeNull()
    expect(statementProblem({ ...ok, reference: "  " })).not.toBeNull()
    expect(statementProblem({ ...ok, date: "" })).not.toBeNull()
  })
  it("refuses a reference over 60 characters", () => expect(statementProblem({ ...ok, reference: "x".repeat(61) })).not.toBeNull())
})

describe("statement line entry", () => {
  it("accepts a payment and a charge back", () => {
    expect(lineProblem({ policyNumber: "P1", amount: "90.5" })).toBeNull()
    expect(lineProblem({ policyNumber: "", amount: "-12" })).toBeNull()
  })
  it("refuses zero, empty and words", () => {
    for (const a of ["0", "", "abc"]) expect(lineProblem({ policyNumber: "P1", amount: a })).not.toBeNull()
  })
})

describe("difference wording", () => {
  it("says matches, more or short", () => {
    expect(differenceLabel(100, 100)).toBe("Matches")
    expect(differenceLabel(100, 90)).toBe("Short by R10.00")
    expect(differenceLabel(100, 110.5)).toBe("Paid R10.50 more")
  })
  it("does not show a difference from rounding noise", () => expect(differenceLabel(0.3, 0.1 + 0.2)).toBe("Matches"))
})

import { clawbackProblem, riskLabel } from "./statements.logic"
describe("clawback entry", () => {
  it("accepts an amount within what is left, with a reason", () => {
    expect(clawbackProblem({ amount: "40", reason: "Cancelled month 3" }, 100)).toBeNull()
    expect(clawbackProblem({ amount: "100", reason: "All" }, 100)).toBeNull()
  })
  it("refuses zero, negative, words and more than is left", () => {
    for (const a of ["0", "-1", "", "x", "100.01"]) expect(clawbackProblem({ amount: a, reason: "r" }, 100)).not.toBeNull()
  })
  it("needs a reason", () => { expect(clawbackProblem({ amount: "5", reason: "  " }, 100)).not.toBeNull(); expect(clawbackProblem({ amount: "5", reason: "x".repeat(201) }, 100)).not.toBeNull() })
})
describe("policy risk wording", () => {
  it("flags cancelled and lapsed only", () => {
    expect(riskLabel("CANCELLED")).toBe("Policy cancelled")
    expect(riskLabel("LAPSED")).toBe("Policy lapsed: at risk")
    expect(riskLabel("ACTIVE")).toBeNull()
    expect(riskLabel(null)).toBeNull()
  })
})

import { proposalFill, clawbackProposalUrl } from "./statements.logic"
import { readFileSync } from "node:fs"
describe("clawback suggestion", () => {
  it("fills the amount and says how it was worked out", () => {
    expect(proposalFill({ amount: 33.333, daysLeft: 100, termDays: 365, note: "x" })).toEqual({ amount: "33.33", reason: "Pro rata: 100 of 365 days of the term left" })
  })
  it("fills nothing for no suggestion or a bad answer", () => {
    expect(proposalFill({ amount: null, daysLeft: 0, termDays: 0, note: "n" })).toBeNull()
    expect(proposalFill({ amount: 0, daysLeft: 0, termDays: 10, note: "n" })).toBeNull()
    expect(proposalFill("oops")).toBeNull()
    expect(proposalFill(null)).toBeNull()
  })
  it("asks the server, and records nothing by itself", () => {
    expect(clawbackProposalUrl("e 1")).toBe("/api/v1/insurance-brokerage/expected-commissions/e%201/clawback-proposal")
    const src = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/AgreementsPanel.tsx`, "utf8")
    expect(src).toContain("onSuccess: p => { const f = proposalFill(p); setHint(p?.note ?? \"\"); if (f) setC(f) }")
    expect(src.match(/apiClient\.post\(`\$\{BASE\}\/expected-commissions/g)?.length).toBe(1)
  })
})

import { canTakeBack } from "./statements.logic"
describe("who can take commission back", () => {
  it("allows still-expected rows and void rows of cancelled policies only", () => {
    expect(canTakeBack("EXPECTED", "ACTIVE")).toBe(true)
    expect(canTakeBack("EXPECTED", "LAPSED")).toBe(true)
    expect(canTakeBack("VOID", "CANCELLED")).toBe(true)
    expect(canTakeBack("VOID", "ACTIVE")).toBe(false)
    expect(canTakeBack("VOID", "EXPIRED")).toBe(false)
    expect(canTakeBack("OTHER", "CANCELLED")).toBe(false)
  })
})
