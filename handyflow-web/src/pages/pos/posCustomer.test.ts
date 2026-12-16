import { describe, it, expect } from "vitest"
import { searchable, pickDetail, blockedNotice, afterTyping } from "./posCustomer"

const c = { id: "1", name: "Smith Hardware", email: "a@b.co.za", phone: "082", blocked: false }

describe("posCustomer", () => {
  it("asks only from two characters, trimmed", () => {
    expect(searchable("s")).toBeNull()
    expect(searchable("  ")).toBeNull()
    expect(searchable(" Sm ")).toBe("Sm")
  })
  it("shows email and phone when there are some", () => {
    expect(pickDetail(c)).toBe("a@b.co.za · 082")
    expect(pickDetail({ ...c, email: null })).toBe("082")
    expect(pickDetail({ ...c, email: null, phone: null })).toBe("")
  })
  it("warns for a blocked customer only", () => {
    expect(blockedNotice(c)).toBe("")
    expect(blockedNotice(null)).toBe("")
    expect(blockedNotice({ ...c, blocked: true })).toMatch(/blocked in CRM/)
  })
  it("keeps the link only while the text still is the picked name", () => {
    expect(afterTyping(c, "Smith Hardware")).toBe(c)
    expect(afterTyping(c, "Smith Hardwar")).toBeNull()
    expect(afterTyping(null, "x")).toBeNull()
  })
})
