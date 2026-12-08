import { describe, expect, it } from "vitest"
import { newPasswordProblem } from "./portalPassword"

describe("newPasswordProblem", () => {
  it("rejects short passwords", () => {
    expect(newPasswordProblem("short", "short")).toMatch(/8 characters/)
  })
  it("rejects mismatch", () => {
    expect(newPasswordProblem("longenough1", "longenough2")).toMatch(/match/)
  })
  it("accepts a good pair", () => {
    expect(newPasswordProblem("longenough1", "longenough1")).toBeNull()
  })
})
