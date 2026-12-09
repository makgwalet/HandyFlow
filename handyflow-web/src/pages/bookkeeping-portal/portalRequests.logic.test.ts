import { describe, expect, it } from "vitest"
import { answerBody, answerProblem, fileProblem, fileSizeText, kindLabel, openCount, MAX_FILES, MAX_FILE_BYTES } from "./portalRequests.logic"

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

describe("sending a file", () => {
  it("lets a file stand in for words", () => {
    expect(answerProblem({ answer: "", documentRef: "" }, 0)).not.toBeNull()
    expect(answerProblem({ answer: "", documentRef: "" }, 1)).toBeNull()
  })
  it("accepts documents and photos, refuses other things", () => {
    expect(fileProblem("Statement.PDF", 1000, 0)).toBeNull()
    expect(fileProblem("slip.jpeg", 1000, 2)).toBeNull()
    expect(fileProblem("notes.txt", 1000, 0)).not.toBeNull()
    expect(fileProblem("program.exe", 1000, 0)).not.toBeNull()
    expect(fileProblem("noextension", 1000, 0)).not.toBeNull()
  })
  it("refuses empty, too large, and too many", () => {
    expect(fileProblem("a.pdf", 0, 0)).toMatch(/empty/)
    expect(fileProblem("a.pdf", MAX_FILE_BYTES, 0)).toBeNull()
    expect(fileProblem("a.pdf", MAX_FILE_BYTES + 1, 0)).toMatch(/10 MB/)
    expect(fileProblem("a.pdf", 10, MAX_FILES)).toMatch(/up to 5 files/)
  })
  it("writes sizes people can read", () => {
    expect(fileSizeText(500)).toBe("500 B")
    expect(fileSizeText(2048)).toBe("2 KB")
    expect(fileSizeText(3 * 1024 * 1024)).toBe("3.0 MB")
  })
})
