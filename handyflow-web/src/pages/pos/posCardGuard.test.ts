import { describe, it, expect } from "vitest"
import { looksLikeCardNumber, referenceWarning, CARD_NUMBER_WARNING } from "./posCardGuard"

describe("card number guard", () => {
  it("flags card-length digit runs in common shapes", () => {
    for (const t of ["4111111111111111", "4111 1111 1111 1111", "4111-1111-1111-1111", "378282246310005", "auth 4111 1111 1111 1111 ok"])
      expect(looksLikeCardNumber(t), t).toBe(true)
  })
  it("leaves ordinary references alone", () => {
    for (const t of ["", "A1B2C3", "123456", "AUTH 884213", "EFT-20261217-001", "4111 1111 1111", "12345678901234567890"])
      expect(looksLikeCardNumber(t), t).toBe(false)
    expect(looksLikeCardNumber(null)).toBe(false)
  })
  it("gives a warning that never repeats the text", () => {
    expect(referenceWarning("4111111111111111")).toBe(CARD_NUMBER_WARNING)
    expect(CARD_NUMBER_WARNING).not.toMatch(/\d{4}/)
    expect(referenceWarning("AUTH 884213")).toBeNull()
  })
})
