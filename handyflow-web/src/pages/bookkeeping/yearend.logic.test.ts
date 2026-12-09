import { describe, it, expect } from "vitest"
import { closingBody, draftedMessage, monthBody, monthName, resultWord, yearEndMonthProblem } from "./yearend.logic"

describe("year end logic", () => {
  it("names months and rejects a missing or impossible one", () => {
    expect(monthName(2)).toBe("February")
    expect(monthName(null)).toBe("")
    expect(yearEndMonthProblem(null)).not.toBeNull()
    expect(yearEndMonthProblem(13)).not.toBeNull()
    expect(yearEndMonthProblem(12)).toBeNull()
  })
  it("builds the request bodies", () => {
    expect(monthBody(2)).toEqual({ month: 2 })
    expect(closingBody(2026)).toEqual({ endYear: 2026 })
    expect(closingBody(null)).toEqual({})
  })
  it("words a profit and a loss", () => {
    expect(resultWord(10)).toBe("Net profit")
    expect(resultWord(-10)).toBe("Net loss")
    expect(resultWord(0)).toBe("Net profit")
  })
  it("says the journal is a draft", () => {
    expect(draftedMessage("J-5")).toMatch(/Closing journal J-5 drafted/)
    expect(draftedMessage(undefined)).toMatch(/^Closing journal drafted/)
  })
})
