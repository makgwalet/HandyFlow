import { describe, it, expect } from "vitest"
import { searchTerm, MIN_SEARCH_CHARS } from "./ClientSearchSelect"

describe("client search", () => {
  it("waits for enough letters and trims", () => {
    expect(MIN_SEARCH_CHARS).toBe(2)
    expect(searchTerm("")).toBeNull()
    expect(searchTerm(" a ")).toBeNull()
    expect(searchTerm("  Na ")).toBe("Na")
  })
})
