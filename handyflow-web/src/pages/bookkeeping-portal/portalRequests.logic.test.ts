import { describe, expect, it } from "vitest"
import { answerBody, answerProblem, kindLabel, openCount } from "./portalRequests.logic"

describe("answering a request", () => {
  it("needs an answer or a place for the document", () => {
    expect(answerProblem({ answer: "", documentRef: "" })).not.toBeNull()
    expect(answerProblem({ answer: " a ", documentRef: "  " })).not.toBeNull()
    expect(answerProblem({ answer: "It was stock", documentRef: "" })).toBeNull()
    expect(answerProblem({ answer: "", documentRef: "Emailed on 3 Dec" })).toBeNull()
  })
  it("sends trimmed text and null for what was left empty", () => {
    expect(answerBody({ answer: "  Stock  ", documentRef: "" })).toEqual({ answer: "Stock", documentRef: null })
  })
  it("counts the open ones", () => { expect(openCount([{ status: "OPEN" }, { status: "ANSWERED" }, { status: "OPEN" }])).toBe(2) })
  it("labels the kinds", () => { expect(kindLabel("MISSING_DOCUMENT")).toBe("Document needed"); expect(kindLabel("QUESTION")).toBe("Question") })
})
