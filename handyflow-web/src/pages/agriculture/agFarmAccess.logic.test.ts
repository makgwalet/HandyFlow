import { describe, it, expect } from "vitest"
import { canSetFarmAccess, toggleFarm, buildRequest, isChanged, describeAccess } from "./agFarmAccess.logic"

describe("farm access panel logic", () => {
  it("only an owner sets access", () => {
    expect(canSetFarmAccess(["AGRICULTURE_ADMIN"])).toBe(true)
    expect(canSetFarmAccess(["AGRICULTURE_FARM_SETUP_MANAGE", "AGRICULTURE_READ"])).toBe(false)
    expect(canSetFarmAccess(null)).toBe(false)
  })
  it("toggling adds, then removes", () => {
    expect(toggleFarm(["a"], "b")).toEqual(["a", "b"])
    expect(toggleFarm(["a", "b"], "a")).toEqual(["b"])
  })
  it("'every farm' sends no list, even if farms were ticked", () => {
    expect(buildRequest(false, ["a"], ["a"])).toEqual({ restricted: false, farmIds: [] })
  })
  it("'only these' sends the ticked farms that are still active, and an empty tick list stays empty (no farms)", () => {
    expect(buildRequest(true, ["a", "gone"], ["a", "b"])).toEqual({ restricted: true, farmIds: ["a"] })
    expect(buildRequest(true, [], ["a"])).toEqual({ restricted: true, farmIds: [] })
  })
  it("a change is a different mode or a different set, in any order", () => {
    const saved = { userId: "u", restricted: true, farmIds: ["a", "b"] }
    expect(isChanged(saved, true, ["b", "a"])).toBe(false)
    expect(isChanged(saved, true, ["a"])).toBe(true)
    expect(isChanged(saved, false, [])).toBe(true)
    expect(isChanged({ userId: "u", restricted: false, farmIds: [] }, false, ["x"])).toBe(false)
    expect(isChanged(null, true, ["a"])).toBe(false)
  })
  it("describes what the user can use; an empty list says 'No farms', never 'Every farm'", () => {
    const names = { a: "Alpha" }
    expect(describeAccess({ userId: "u", restricted: false, farmIds: [] }, names)).toBe("Every farm")
    expect(describeAccess({ userId: "u", restricted: true, farmIds: [] }, names)).toBe("No farms")
    expect(describeAccess({ userId: "u", restricted: true, farmIds: ["a", "z"] }, names)).toBe("Alpha, A farm that is no longer active")
  })
})
