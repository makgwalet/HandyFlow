import { describe, expect, it } from "vitest"
import { closeBody, closeNoteProblem, closeWarning, hasBlockers, reopenReasonProblem } from "./period.logic"

const clean = { unreconciledBankLines: 0, draftJournals: 0, message: "" }
const open = { unreconciledBankLines: 3, draftJournals: 1, message: "3 bank lines are not reconciled and 1 journal is still a draft" }

describe("close check extras", () => {
  it("an unsigned bank account or open query is a blocker", () => {
    expect(hasBlockers({ ...clean, unsignedBankAccounts: 1 })).toBe(true)
    expect(hasBlockers({ ...clean, openQueries: 2 })).toBe(true)
    expect(hasBlockers({ ...clean, unsignedBankAccounts: 0, openQueries: 0 })).toBe(false)
  })
})

describe("closing a month", () => {
  it("a clean month closes without a note", () => {
    expect(hasBlockers(clean)).toBe(false)
    expect(closeBody(clean, "")).toEqual({ acknowledge: false })
  })
  it("open items need an acknowledgement and a note", () => {
    expect(hasBlockers(open)).toBe(true)
    expect(closeBody(open, "  Client lost the slip ")).toEqual({ acknowledge: true, note: "Client lost the slip" })
    expect(closeNoteProblem("abc")).not.toBeNull()
    expect(closeNoteProblem("Client lost the slip")).toBeNull()
  })
  it("words the warning as a sentence", () => {
    expect(closeWarning(open)).toBe("3 bank lines are not reconciled and 1 journal is still a draft.")
    expect(closeWarning(clean)).toBe("")
  })
})

describe("reopening a month", () => {
  it("needs a real reason", () => {
    expect(reopenReasonProblem("oops")).not.toBeNull()
    expect(reopenReasonProblem("Late supplier invoice found")).toBeNull()
  })
})
