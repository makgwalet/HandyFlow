import { describe, expect, it } from "vitest"
import { daysLeftText, lookaheadProblem, outcomeLabel, outcomeProblem, outcomeRequest, summaryLine } from "./renewals.logic"

describe("days left wording", () => {
  it("handles today, future and past", () => {
    expect(daysLeftText(0)).toBe("today")
    expect(daysLeftText(1)).toBe("in 1 day")
    expect(daysLeftText(5)).toBe("in 5 days")
    expect(daysLeftText(-1)).toBe("1 day ago")
    expect(daysLeftText(-12)).toBe("12 days ago")
  })
})

describe("checking an outcome", () => {
  it("lets a renewal through with no note", () => expect(outcomeProblem("RENEWED", "")).toBeNull())
  it("needs a reason for anything else", () => {
    expect(outcomeProblem("MOVED", "")).toBe("Say why in a few words")
    expect(outcomeProblem("DECLINED", "no")).toBe("Say why in a few words")
    expect(outcomeProblem("LAPSED", "Stopped paying")).toBeNull()
  })
  it("needs a known outcome", () => expect(outcomeProblem("OTHER", "x")).toBe("Choose what happened at renewal"))
  it("limits the note and refuses an identity number", () => {
    expect(outcomeProblem("MOVED", "x".repeat(501))).toBe("The note is too long")
    expect(outcomeProblem("MOVED", "x".repeat(500))).toBeNull()
    expect(outcomeProblem("RENEWED", "id 8001015009087")).toBe("Do not put identity numbers in a note")
    expect(outcomeProblem("RENEWED", "policy 123456789012")).toBeNull()
  })
  it("sends a trimmed note, or null", () => {
    expect(outcomeRequest("MOVED", "  cheaper  ")).toEqual({ outcome: "MOVED", note: "cheaper" })
    expect(outcomeRequest("RENEWED", "  ")).toEqual({ outcome: "RENEWED", note: null })
  })
  it("labels outcomes", () => expect(outcomeLabel("MOVED")).toBe("Moved to another insurer"))
})

describe("look-ahead", () => {
  it("accepts 14 to 365 whole days", () => {
    expect(lookaheadProblem("14")).toBeNull()
    expect(lookaheadProblem("365")).toBeNull()
  })
  it("refuses the rest", () => {
    for (const bad of ["13", "366", "", "abc", "30.5"]) expect(lookaheadProblem(bad)).toBe("Choose between 14 and 365 days")
  })
})

describe("summary line", () => {
  it("says when nothing is due", () => expect(summaryLine([])).toBe("Nothing is due for renewal in this window."))
  it("says when all are done", () => expect(summaryLine([{ state: "DONE" }])).toBe("Every renewal in this window has an outcome recorded."))
  it("counts open and overdue", () => {
    expect(summaryLine([{ state: "URGENT" }, { state: "DONE" }])).toBe("1 still to deal with.")
    expect(summaryLine([{ state: "OVERDUE" }, { state: "UPCOMING" }, { state: "DONE" }])).toBe("2 still to deal with, 1 overdue.")
  })
})
