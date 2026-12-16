import { describe, it, expect } from "vitest"
import { movementProblem, newClientKey } from "./posCashMovement"

describe("movementProblem", () => {
  it("accepts a normal drop and a paid-out with a reason", () => {
    expect(movementProblem("DROP", "300", "")).toBeNull()
    expect(movementProblem("DROP", "300.50", "")).toBeNull()
    expect(movementProblem("PAID_OUT", "40", "cleaner")).toBeNull()
    expect(movementProblem("PAID_IN", "100", "")).toBeNull()
  })
  it("refuses a missing, zero, negative, odd or over-precise amount", () => {
    for (const a of ["", " ", "0", "-5", "abc", "1.005", "1e3"]) expect(movementProblem("DROP", a, "")).not.toBeNull()
  })
  it("needs a reason for a paid-out only", () => {
    expect(movementProblem("PAID_OUT", "40", "  ")).not.toBeNull()
    expect(movementProblem("DROP", "40", "")).toBeNull()
  })
  it("keeps the reason short", () => {
    expect(movementProblem("DROP", "5", "x".repeat(201))).not.toBeNull()
    expect(movementProblem("DROP", "5", "x".repeat(200))).toBeNull()
  })
})

describe("newClientKey", () => {
  it("gives different keys that fit the server's 64 characters", () => {
    const a = newClientKey(), b = newClientKey()
    expect(a).not.toBe(b)
    expect(a.length).toBeLessThanOrEqual(64)
  })
})
