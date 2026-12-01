import { describe, expect, it } from "vitest"
import { parseAmount, preferenceBody, preferenceProblem, type PreferenceDraft } from "./preference.logic"

const draft: PreferenceDraft = { estimatedValue: "1 200 000", ourPrice: "1100000", lowestPrice: "", basis: "bbbee", level: "2", goalPoints: "" }

describe("parseAmount", () => {
  it("reads spaces, commas and points the way South Africans type them", () => {
    expect(parseAmount("1 250 000,50")).toBe(1250000.5)
    expect(parseAmount("1250000.50")).toBe(1250000.5)
    expect(parseAmount("1 000")).toBe(1000)
  })
  it("refuses anything else", () => {
    expect(parseAmount("")).toBeNull()
    expect(parseAmount("R1000")).toBeNull()
    expect(parseAmount("-5")).toBeNull()
    expect(parseAmount("1.2.3")).toBeNull()
  })
})

describe("preferenceProblem", () => {
  it("is null for a complete form", () => expect(preferenceProblem(draft)).toBeNull())
  it("asks for the value and the price first", () => {
    expect(preferenceProblem({ ...draft, estimatedValue: "" })).toMatch(/tender value/)
    expect(preferenceProblem({ ...draft, ourPrice: "0" })).toMatch(/your price/)
  })
  it("lets the lowest price be blank but not nonsense", () => {
    expect(preferenceProblem({ ...draft, lowestPrice: "" })).toBeNull()
    expect(preferenceProblem({ ...draft, lowestPrice: "abc" })).toMatch(/lowest price/)
  })
  it("needs goal points when scoring specific goals", () => {
    expect(preferenceProblem({ ...draft, basis: "goals", goalPoints: "" })).toMatch(/specific goals/)
    expect(preferenceProblem({ ...draft, basis: "goals", goalPoints: "12" })).toBeNull()
  })
})

describe("preferenceBody", () => {
  it("sends the level, not goal points, when scoring by B-BBEE", () => {
    expect(preferenceBody(draft)).toEqual({ estimatedValue: 1200000, ourPrice: 1100000, lowestPrice: null, bbbeeLevel: 2, preferencePoints: null })
  })
  it("sends goal points, not the level, when scoring specific goals", () => {
    expect(preferenceBody({ ...draft, basis: "goals", goalPoints: "12,5", lowestPrice: "1 000 000" }))
      .toEqual({ estimatedValue: 1200000, ourPrice: 1100000, lowestPrice: 1000000, bbbeeLevel: null, preferencePoints: 12.5 })
  })
})
