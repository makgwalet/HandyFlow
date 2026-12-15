import { describe, expect, it } from "vitest"
import { needLine, roomNameError, sameSet, toggleId, type Room } from "./rooms.logic"

const rooms: Room[] = [
  { id: "a", name: "Chair 1", active: true },
  { id: "b", name: "Chair 2", active: true },
  { id: "c", name: "Old room", active: false },
]

describe("room names", () => {
  it("needs a name", () => { expect(roomNameError("  ", rooms)).toBe("Give the room a name.") })
  it("refuses a repeat whatever the capitals", () => { expect(roomNameError("chair  1", rooms)).toBe("You already have a room called chair 1.") })
  it("lets a room keep its own name when renamed", () => { expect(roomNameError("Chair 1", rooms, "a")).toBeNull() })
  it("refuses a name that is too long", () => { expect(roomNameError("x".repeat(101), rooms)).toContain("100") })
  it("accepts a new name", () => { expect(roomNameError("Chair 3", rooms)).toBeNull() })
})

describe("ticking rooms", () => {
  it("adds and removes", () => {
    expect(toggleId(["a"], "b")).toEqual(["a", "b"])
    expect(toggleId(["a", "b"], "a")).toEqual(["b"])
  })
  it("compares as a set", () => {
    expect(sameSet(["a", "b"], ["b", "a"])).toBe(true)
    expect(sameSet(["a"], ["a", "b"])).toBe(false)
  })
})

describe("what a service needs", () => {
  it("says no room when none is ticked", () => { expect(needLine([], rooms)).toContain("No room needed") })
  it("names one room", () => { expect(needLine(["a"], rooms)).toBe("Needs Chair 1 to be free.") })
  it("names several", () => { expect(needLine(["a", "b"], rooms)).toBe("Needs one of these to be free: Chair 1, Chair 2.") })
  it("warns when every ticked room is switched off", () => { expect(needLine(["c"], rooms)).toContain("switched off") })
})
