import { describe, it, expect } from "vitest"
import { searchTerm, MIN_SEARCH_CHARS, withoutExcluded } from "./ClientSearchSelect"

describe("client search", () => {
  it("waits for enough letters and trims", () => {
    expect(MIN_SEARCH_CHARS).toBe(2)
    expect(searchTerm("")).toBeNull()
    expect(searchTerm(" a ")).toBeNull()
    expect(searchTerm("  Na ")).toBe("Na")
  })
  it("hides clients that are already taken", () => {
    const rows = [{ id: "a" }, { id: "b" }]
    expect(withoutExcluded(rows, new Set(["a"]))).toEqual([{ id: "b" }])
    expect(withoutExcluded(rows)).toEqual(rows)
    expect(withoutExcluded(rows, new Set())).toEqual(rows)
  })
})
