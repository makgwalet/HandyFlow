import { describe, it, expect, beforeEach } from "vitest"
import { getStoredTill, setStoredTill, withTill } from "./posTill"

describe("posTill", () => {
  beforeEach(() => localStorage.clear())

  it("remembers and forgets the chosen till", () => {
    expect(getStoredTill()).toBeNull()
    setStoredTill("t1")
    expect(getStoredTill()).toBe("t1")
    setStoredTill(null)
    expect(getStoredTill()).toBeNull()
  })

  it("adds the header and keeps the idempotency key", () => {
    expect(withTill("t1", { headers: { "Idempotency-Key": "k" } })).toEqual({ headers: { "Idempotency-Key": "k", "X-Pos-Till": "t1" } })
    expect(withTill("t1")).toEqual({ headers: { "X-Pos-Till": "t1" } })
  })

  it("leaves the request alone when there is no till", () => {
    const c = { headers: { "Idempotency-Key": "k" } }
    expect(withTill(null, c)).toBe(c)
    expect(withTill(null)).toEqual({})
  })
})
