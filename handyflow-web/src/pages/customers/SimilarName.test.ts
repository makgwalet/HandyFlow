import { describe, expect, it } from "vitest"
import { isSimilarNameWarning } from "./apiError"

describe("similar name warning", () => {
  it("recognises the server's refusal for a name that looks like an existing customer", () => {
    expect(isSimilarNameWarning("A customer named 'Acme Plumbing Durban' already exists and looks very similar to 'Acme Plumbing Umhlanga'. If this is a different company or a different branch, choose Create anyway.")).toBe(true)
  })
  it("does not offer Create anyway for an email clash or any other error", () => {
    expect(isSimilarNameWarning("A customer with email 'a@b.co' already exists")).toBe(false)
    expect(isSimilarNameWarning("Something went wrong. Please try again.")).toBe(false)
    expect(isSimilarNameWarning("")).toBe(false)
    expect(isSimilarNameWarning(undefined)).toBe(false)
  })
})
