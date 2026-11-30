import { describe, expect, it } from "vitest"
import { bannerText, cleanName, failureMessage, nameError, quoteState, reasonError, showsVat, type PublicQuote } from "./publicQuote.logic"

const base: PublicQuote = { quoteNumber: "Q-1", status: "SENT", companyName: "Mokoena Plumbing", subtotal: 100, vatTotal: 15, total: 115, expiresAt: null, lineItems: [], actionable: true }

describe("quoteState", () => {
  it("is open only while the quote can still be answered", () => {
    expect(quoteState(base)).toBe("open")
    expect(quoteState({ status: "SENT", actionable: false })).toBe("expired")
    expect(quoteState({ status: "EXPIRED", actionable: false })).toBe("expired")
    expect(quoteState({ status: "ACCEPTED", actionable: false })).toBe("accepted")
    expect(quoteState({ status: "INVOICED", actionable: false })).toBe("accepted")
    expect(quoteState({ status: "REJECTED", actionable: false })).toBe("declined")
    expect(quoteState({ status: "DRAFT", actionable: false })).toBe("closed")
  })
})

describe("name and reason checks", () => {
  it("needs a real name, collapsed to single spaces", () => {
    expect(cleanName("  Thandeka   Dlamini ")).toBe("Thandeka Dlamini")
    expect(nameError("")).not.toBeNull()
    expect(nameError(" T ")).not.toBeNull()
    expect(nameError("Thandeka Dlamini")).toBeNull()
    expect(nameError("a".repeat(201))).not.toBeNull()
  })
  it("caps the reason at 500 characters but does not require one", () => {
    expect(reasonError("")).toBeNull()
    expect(reasonError("x".repeat(500))).toBeNull()
    expect(reasonError("x".repeat(501))).not.toBeNull()
  })
})

describe("banner", () => {
  it("shows nothing while the quote is open", () => expect(bannerText(base)).toBeNull())
  it("names who accepted", () => {
    const b = bannerText({ ...base, status: "ACCEPTED", actionable: false, acceptedByName: "Thandeka" })
    expect(b?.tone).toBe("ok"); expect(b?.text).toContain("Accepted by Thandeka")
  })
  it("repeats the decline reason", () => {
    expect(bannerText({ ...base, status: "REJECTED", actionable: false, rejectionReason: "Too dear" })?.text).toContain("Too dear")
  })
  it("tells an expired quote's reader who to contact", () => {
    expect(bannerText({ ...base, status: "EXPIRED", actionable: false })?.text).toContain("Mokoena Plumbing")
  })
})

describe("showsVat and failureMessage", () => {
  it("hides VAT when the quote has none", () => { expect(showsVat({ vatTotal: 0 })).toBe(false); expect(showsVat({ vatTotal: 15 })).toBe(true) })
  it("explains a dead link", () => expect(failureMessage({ response: { status: 404 } })).toMatch(/isn't valid/))
  it("uses the server's message when it sends one", () => expect(failureMessage({ response: { status: 400, data: { message: "Please type your full name" } } })).toBe("Please type your full name"))
  it("falls back to a generic retry message", () => expect(failureMessage(new Error("x"))).toMatch(/try again/))
})
