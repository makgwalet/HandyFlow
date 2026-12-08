import { describe, it, expect } from "vitest"
import { acknowledgedBy, answerProblem, canRespond, hasAcknowledged, questionProblem, questionsFor, standingText, type Overview } from "./committeeResponses.logic"

const o = (over: Partial<Overview> = {}): Overview => ({ meetingId: "m", reportsInPack: 3, acknowledgedByMe: 1, unacknowledgedByMe: 2, openQuestions: 0, myAcknowledged: ["r1"], responses: [
  { id: "a", reportId: "r1", userId: "u1", name: "Thandi", kind: "ACKNOWLEDGED", body: null, answer: null, answeredAt: null, createdAt: "" },
  { id: "q", reportId: "r2", userId: "u1", name: "Thandi", kind: "QUESTION", body: "Why was this late?", answer: null, answeredAt: null, createdAt: "" }], ...over })

describe("committee responses logic", () => {
  it("checks the text length like the server", () => {
    expect(questionProblem("why?")).not.toBeNull()
    expect(questionProblem("Why was the count not observed?")).toBeNull()
    expect(answerProblem("x".repeat(1001))).not.toBeNull()
    expect(answerProblem("It was observed in March.")).toBeNull()
  })
  it("finds responses per report", () => {
    expect(questionsFor(o(), "r2")).toHaveLength(1)
    expect(questionsFor(o(), "r1")).toHaveLength(0)
    expect(acknowledgedBy(o(), "r1")).toEqual(["Thandi"])
    expect(hasAcknowledged(o(), "r1")).toBe(true)
    expect(hasAcknowledged(o(), "r2")).toBe(false)
  })
  it("says where the member stands", () => {
    expect(standingText(undefined)).toBeNull()
    expect(standingText(o({ reportsInPack: 0 }))).toBeNull()
    expect(standingText(o())).toBe("You have acknowledged 1 of 3 reports.")
    expect(standingText(o({ unacknowledgedByMe: 0, openQuestions: 1 }))).toBe("You have acknowledged every report in the pack. 1 question is waiting for an answer.")
    expect(standingText(o({ openQuestions: 2 }))).toContain("2 questions are waiting")
  })
  it("takes responses until a meeting is cancelled", () => {
    expect(canRespond("PLANNED")).toBe(true)
    expect(canRespond("HELD")).toBe(true)
    expect(canRespond("CANCELLED")).toBe(false)
  })
})
