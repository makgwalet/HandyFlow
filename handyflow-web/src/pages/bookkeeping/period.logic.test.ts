import { describe, expect, it } from "vitest"
import { closeBody, closeNoteProblem, closeWarning, hasBlockers, reopenReasonProblem } from "./period.logic"

const clean = { unreconciledBankLines: 0, draftJournals: 0, message: "" }
const open = { unreconciledBankLines: 3, draftJournals: 1, message: "3 bank lines are not reconciled and 1 journal is still a draft" }

describe("close check extras", () => {
  it("an unsigned bank account or open query is a blocker", () => {
    expect(hasBlockers({ ...clean, unsignedBankAccounts: 1 })).toBe(true)
    expect(hasBlockers({ ...clean, openQueries: 2 })).toBe(true)
    expect(hasBlockers({ ...clean, unreviewedReconciliations: 1 })).toBe(true)
    expect(hasBlockers({ ...clean, unreviewedReconciliations: 0 })).toBe(false)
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

import { eventText, eventWhen, type PeriodEvent } from "./period.logic"
const ev = (o: Partial<PeriodEvent>): PeriodEvent => ({ id: "e", event: "CLOSED", note: null, unreconciled: 0, drafts: 0, doneBy: "u", doneByName: "Thandi Mokoena", doneAt: "2026-03-31T10:00:00Z", ...o })
describe("month history wording", () => {
  it("a clean close, one with items open, and a reopen", () => {
    expect(eventText(ev({}))).toBe("Closed by Thandi Mokoena")
    expect(eventText(ev({ unreconciled: 1 }))).toBe("Closed by Thandi Mokoena with 1 bank line not categorised still open")
    expect(eventText(ev({ unreconciled: 3, drafts: 2 }))).toBe("Closed by Thandi Mokoena with 3 bank lines not categorised and 2 draft journals still open")
    expect(eventText(ev({ event: "REOPENED" }))).toBe("Reopened by Thandi Mokoena")
  })
  it("an unknown person and an unknown event do not break it", () => {
    expect(eventText(ev({ doneByName: null }))).toBe("Closed by Someone")
    expect(eventText(ev({ event: "SIGNED", doneByName: " " }))).toBe("SIGNED by Someone")
  })
  it("a bad date gives nothing rather than Invalid Date", () => { expect(eventWhen("nonsense")).toBe(""); expect(eventWhen("2026-03-31T10:00:00Z")).not.toBe("") })
})

import { clientEventText } from "./period.logic"
describe("client-wide history line", () => {
  it("puts the month first, then what happened", () => {
    const e = { id: "1", event: "REOPENED", note: null, unreconciled: 0, drafts: 0, doneBy: null, doneByName: "Sam", doneAt: "2026-10-09T08:00:00Z", periodYear: 2026, periodMonth: 9 }
    expect(clientEventText(e, (y, m) => `${y}-${m}`)).toBe("2026-9: Reopened by Sam")
  })
})
