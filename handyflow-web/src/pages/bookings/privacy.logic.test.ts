import { describe, expect, it } from "vitest"
import { actionText, exportFileName, lookupError, removeMessage, retentionValue } from "./privacy.logic"

describe("privacy screen logic", () => {
  it("needs an email or a phone number", () => {
    expect(lookupError("", "")).toContain("email address or phone")
    expect(lookupError("", "12345")).not.toBeNull()
    expect(lookupError("", "082 555 0101")).toBeNull()
    expect(lookupError("a@b.co", "")).toBeNull()
    expect(lookupError("nonsense", "")).toContain("does not look right")
  })
  it("says what a removal did", () => {
    expect(removeMessage(0, 0)).toBe("No finished appointments had details to remove.")
    expect(removeMessage(1, 0)).toBe("Removed the personal details from 1 finished appointment.")
    expect(removeMessage(3, 0)).toContain("3 finished appointments")
    expect(removeMessage(2, 1)).toContain("1 booking is still waiting")
    expect(removeMessage(2, 2)).toContain("2 bookings are still waiting")
  })
  it("reads the retention box", () => {
    expect(retentionValue("")).toEqual({ value: null })
    expect(retentionValue(" 24 ")).toEqual({ value: 24 })
    expect(retentionValue("5")).toHaveProperty("error")
    expect(retentionValue("121")).toHaveProperty("error")
    expect(retentionValue("7.5")).toHaveProperty("error")
    expect(retentionValue("abc")).toHaveProperty("error")
  })
  it("names things", () => {
    expect(exportFileName("2026-12-14")).toBe("Customer data 2026-12-14.json")
    expect(actionText("REMOVE")).toBe("Removed their details")
    expect(actionText("X")).toBe("X")
  })
})
