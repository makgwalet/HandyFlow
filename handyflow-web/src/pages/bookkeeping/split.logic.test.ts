import { describe, it, expect } from "vitest"
import { emptyParts, remaining, splitBody, splitDoneMessage, splitProblem, type SplitPartInput } from "./split.logic"

const p = (accountId: string, amount: string, note = ""): SplitPartInput => ({ accountId, amount, note })

describe("split logic", () => {
  it("starts with two empty parts", () => { expect(emptyParts().length).toBe(2) })
  it("works in cents so 0.1 + 0.2 style sums are exact", () => {
    expect(remaining(0.3, [p("a", "0.1"), p("b", "0.2")])).toBe(0)
    expect(remaining(115, [p("a", "100")])).toBe(15)
    expect(remaining(115, [p("a", "100"), p("b", "20")])).toBe(-5)
    expect(remaining(115, [p("a", "abc")])).toBe(115)
  })
  it("says what is wrong, in order", () => {
    expect(splitProblem(115, [p("a", "115")])).toMatch(/at least two/)
    expect(splitProblem(115, [p("", "100"), p("b", "15")])).toMatch(/Choose an account for part 1/)
    expect(splitProblem(115, [p("a", "100"), p("b", "0")])).toMatch(/Part 2 needs an amount above zero/)
    expect(splitProblem(115, [p("a", "100"), p("b", "x")])).toMatch(/Part 2 needs an amount/)
    expect(splitProblem(115, [p("a", "100"), p("b", "10")])).toBe("5.00 is still to allocate.")
    expect(splitProblem(115, [p("a", "100"), p("b", "20")])).toBe("5.00 too much has been allocated.")
    expect(splitProblem(115, [p("a", "100"), p("b", "15")])).toBeNull()
  })
  it("builds the request with numbers and a null note when blank", () => {
    expect(splitBody([p("a", "100,00", " Fuel "), p("b", "15")])).toEqual({ parts: [{ accountId: "a", amount: 100, note: "Fuel" }, { accountId: "b", amount: 15, note: null }] })
  })
  it("says undo reverses all of it", () => { expect(splitDoneMessage(3)).toMatch(/over 3 accounts.*Undo categorisation/) })
})
