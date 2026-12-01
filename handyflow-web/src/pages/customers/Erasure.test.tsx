import { describe, it, expect } from "vitest"
import { confirmsErasure } from "./erasure.logic"

describe("erasure confirmation", () => {
  it("needs the exact name, ignoring case and spaces", () => {
    expect(confirmsErasure("Acme Plumbing", "  acme plumbing ")).toBe(true)
    expect(confirmsErasure("Acme Plumbing", "Acme")).toBe(false)
    expect(confirmsErasure("Acme Plumbing", " ")).toBe(false)
    expect(confirmsErasure(null, "x")).toBe(false)
  })
})
