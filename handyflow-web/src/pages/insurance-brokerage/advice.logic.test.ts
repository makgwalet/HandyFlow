import { describe, expect, it } from "vitest"
import { adviceProblem, adviceRequest, correctionStart, emptyAdvice, labelOf, DECISIONS, KINDS, recordsLine, standingText } from "./advice.logic"

const today = "2026-12-19"
const needs = { ...emptyAdvice("NEEDS", today), needsDiscussed: "Fleet of three vans" }
const advice = { ...emptyAdvice("ADVICE", today), adviceSummary: "Recommended cover A", clientDecision: "ACCEPTED" }

describe("checking a record", () => {
  it("accepts good records", () => {
    expect(adviceProblem(needs, today, false)).toBeNull()
    expect(adviceProblem(advice, today, false)).toBeNull()
  })
  it("needs the right text for each kind", () => {
    expect(adviceProblem({ ...needs, needsDiscussed: "ab" }, today, false)).toBe("Say what was discussed")
    expect(adviceProblem({ ...needs, needsDiscussed: "abc" }, today, false)).toBeNull()
    expect(adviceProblem({ ...advice, adviceSummary: "ab" }, today, false)).toBe("Say what advice was given")
    expect(adviceProblem({ ...advice, adviceSummary: "abc" }, today, false)).toBeNull()
    expect(adviceProblem({ ...advice, clientDecision: "" }, today, false)).toBe("Choose the client's decision")
    expect(adviceProblem({ ...needs, kind: "" }, today, false)).toBe("Choose needs analysis or advice")
  })
  it("checks the date", () => {
    expect(adviceProblem({ ...needs, occurredOn: "" }, today, false)).toBe("Enter the date")
    expect(adviceProblem({ ...needs, occurredOn: "2026-12-20" }, today, false)).toBe("The date cannot be in the future")
    expect(adviceProblem({ ...needs, occurredOn: today }, today, false)).toBeNull()
  })
  it("limits the text", () => {
    expect(adviceProblem({ ...needs, needsDiscussed: "n".repeat(2000), coverConsidered: "c".repeat(1000) }, today, false)).toBeNull()
    expect(adviceProblem({ ...needs, needsDiscussed: "n".repeat(2001) }, today, false)).toBe("The needs text is too long")
    expect(adviceProblem({ ...needs, coverConsidered: "c".repeat(1001) }, today, false)).toBe("The cover considered is too long")
    expect(adviceProblem({ ...advice, adviceSummary: "s".repeat(2000) }, today, false)).toBeNull()
    expect(adviceProblem({ ...advice, adviceSummary: "s".repeat(2001) }, today, false)).toBe("The advice summary is too long")
  })
  it("refuses identity numbers anywhere", () => {
    const id = "8001015009087"
    expect(adviceProblem({ ...needs, needsDiscussed: id }, today, false)).toBe("Do not put identity numbers in a record")
    expect(adviceProblem({ ...needs, coverConsidered: id }, today, false)).toBe("Do not put identity numbers in a record")
    expect(adviceProblem({ ...advice, adviceSummary: id }, today, false)).toBe("Do not put identity numbers in a record")
    expect(adviceProblem({ ...needs, correctionNote: id }, today, true)).toBe("Do not put identity numbers in a record")
  })
  it("needs a note to correct", () => {
    expect(adviceProblem({ ...needs, correctionNote: "ab" }, today, true)).toBe("Say what this corrects")
    expect(adviceProblem({ ...needs, correctionNote: "abc" }, today, true)).toBeNull()
    expect(adviceProblem({ ...needs, correctionNote: "n".repeat(500) }, today, true)).toBeNull()
    expect(adviceProblem({ ...needs, correctionNote: "n".repeat(501) }, today, true)).toBe("The correction note is too long")
    expect(adviceProblem({ ...needs, correctionNote: "" }, today, false)).toBeNull()
  })
})

describe("sending a record", () => {
  it("sends only the fields of the kind", () => {
    const n = adviceRequest("c1", { ...needs, coverConsidered: " Comp ", adviceSummary: "leftover", clientDecision: "ACCEPTED" }, null)
    expect(n).toEqual({ clientId: "c1", kind: "NEEDS", occurredOn: today, policyId: null, needsDiscussed: "Fleet of three vans", coverConsidered: "Comp", adviceSummary: null, clientDecision: null, correctionOfId: null, correctionNote: null })
    const a = adviceRequest("c1", { ...advice, policyId: "p1", needsDiscussed: "leftover", coverConsidered: "x" }, null)
    expect(a).toEqual({ clientId: "c1", kind: "ADVICE", occurredOn: today, policyId: "p1", needsDiscussed: null, coverConsidered: null, adviceSummary: "Recommended cover A", clientDecision: "ACCEPTED", correctionOfId: null, correctionNote: null })
  })
  it("sends the note only for a correction", () => {
    expect(adviceRequest("c1", { ...needs, correctionNote: " Wrong count " }, "o1")).toMatchObject({ correctionOfId: "o1", correctionNote: "Wrong count" })
    expect(adviceRequest("c1", { ...needs, correctionNote: "stray" }, null)).toMatchObject({ correctionOfId: null, correctionNote: null })
  })
  it("starts a correction from the old record with today's date", () => {
    const f = correctionStart({ kind: "ADVICE", policyId: "p1", needsDiscussed: null, coverConsidered: null, adviceSummary: "Old", clientDecision: "DECLINED" }, today)
    expect(f).toEqual({ kind: "ADVICE", occurredOn: today, policyId: "p1", needsDiscussed: "", coverConsidered: "", adviceSummary: "Old", clientDecision: "DECLINED", correctionNote: "" })
    expect(correctionStart({ kind: "NEEDS", policyId: null, needsDiscussed: "N", coverConsidered: "C", adviceSummary: null, clientDecision: null }, today)).toMatchObject({ policyId: "", needsDiscussed: "N", coverConsidered: "C" })
  })
})

describe("wording", () => {
  it("labels kinds and decisions", () => {
    expect(labelOf(KINDS, "NEEDS")).toBe("Needs analysis")
    expect(labelOf(DECISIONS, "DEFERRED")).toBe("Put off for now")
    expect(labelOf(DECISIONS, null)).toBe("")
    expect(labelOf(DECISIONS, "X")).toBe("X")
  })
  it("says where a record stands", () => {
    expect(standingText({ correctionOfId: "o", correctionCount: 0 })).toBe("Corrects an earlier record")
    expect(standingText({ correctionOfId: null, correctionCount: 1 })).toBe("Corrected once")
    expect(standingText({ correctionOfId: null, correctionCount: 3 })).toBe("Corrected 3 times")
    expect(standingText({ correctionOfId: null, correctionCount: 0 })).toBe("")
  })
  it("words the list line", () => {
    expect(recordsLine([])).toBe("No records yet.")
    expect(recordsLine([{ kind: "NEEDS" }, { kind: "ADVICE" }])).toBe("1 needs record and 1 advice record.")
    expect(recordsLine([{ kind: "NEEDS" }, { kind: "NEEDS" }, { kind: "ADVICE" }, { kind: "ADVICE" }])).toBe("2 needs records and 2 advice records.")
  })
})
