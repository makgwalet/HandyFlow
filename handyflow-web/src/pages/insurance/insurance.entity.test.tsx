import { describe, expect, it } from "vitest"
import { entityOptions, entityProblem, entityScopeText } from "./insurance.logic"

describe("entity limits", () => {
  it("offers entities only when there are some", () => {
    expect(entityOptions(undefined)).toEqual([])
    expect(entityOptions([{ id: "e1", name: "Acme" }])).toEqual([["e1", "Acme"]])
  })
  it("words who a person sees", () => {
    expect(entityScopeText([])).toBe("All entities")
    expect(entityScopeText(["a"])).toBe("1 entity")
    expect(entityScopeText(["a", "b"])).toBe("2 entities")
  })
  it("makes a limited person choose an entity", () => {
    expect(entityProblem("", [], true)).toBeNull()
    expect(entityProblem("", [["e1", "Acme"]], true)).toMatch(/Choose the entity/)
    expect(entityProblem("e1", [["e1", "Acme"]], true)).toBeNull()
    expect(entityProblem("", [["e1", "Acme"]], false)).toBeNull()
  })
})
