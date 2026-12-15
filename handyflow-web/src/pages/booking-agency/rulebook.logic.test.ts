import { describe, expect, it } from "vitest"
import { canAgreeRulebook, canEditRulebook, canSendRulebook, canWithdrawRulebook, decisionLine, emptyContact, emptyFaq, emptyRulebookForm, formFrom, isChanged, rulebookError, rulebookRequest, rulebookSendError, statusLabel } from "./rulebook.logic"

const form = (over = {}) => ({ ...emptyRulebookForm(), greeting: "Good day, Glow.", ...over })

describe("rulebook form", () => {
  it("trims and leaves out blank rows when sending", () => {
    const r = rulebookRequest(form({ greeting: "  Hi  ", faqs: [emptyFaq(), { question: " Hours? ", answer: " 9 to 5 " }], contacts: [emptyContact(), { ...emptyContact(), name: " Thandi ", phone: "0825551234" }] }))
    expect(r.greeting).toBe("Hi")
    expect(r.faqs).toEqual([{ question: "Hours?", answer: "9 to 5" }])
    expect(r.contacts).toEqual([{ name: "Thandi", role: "", phone: "0825551234", email: "", when: "" }])
  })
  it("says what is wrong, in the server's words", () => {
    expect(rulebookError(form({ faqs: [{ question: "Hours?", answer: "" }] }))).toBe("Question 1 needs both a question and an answer.")
    expect(rulebookError(form({ contacts: [{ ...emptyContact(), name: "Thandi" }] }))).toBe("Contact 1 (Thandi) needs a phone number or an email address.")
    expect(rulebookError(form({ contacts: [{ ...emptyContact(), name: "Thandi", email: "nope" }] }))).toBe("The email address of contact 1 does not look right.")
    expect(rulebookError(form({ contacts: [{ ...emptyContact(), phone: "0825551234" }] }))).toBe("Contact 1 needs a name.")
    expect(rulebookError(form({ greeting: "x".repeat(601) }))).toMatch(/greeting is too long/)
    expect(rulebookError(form({ bookingRules: "x".repeat(3001) }))).toMatch(/booking rules are too long/)
    expect(rulebookError(form({ faqs: Array.from({ length: 31 }, () => ({ question: "q", answer: "a" })) }))).toBe("At most 30 questions and answers.")
    expect(rulebookError(form())).toBeNull()
  })
  it("needs a greeting before it can be sent, but not to save a draft", () => {
    expect(rulebookError(emptyRulebookForm())).toBeNull()
    expect(rulebookSendError(emptyRulebookForm())).toMatch(/greeting/)
    expect(rulebookSendError(form())).toBeNull()
  })
  it("knows what changed", () => {
    const saved = form({ faqs: [{ question: "Q", answer: "A" }] })
    expect(isChanged(formFrom(saved), saved)).toBe(false)
    expect(isChanged(form({ faqs: [{ question: "Q", answer: "A" }, emptyFaq()] }), saved)).toBe(false)
    expect(isChanged(form({ greeting: "Hello" }), saved)).toBe(true)
  })
  it("starts an empty form when there is nothing yet", () => {
    expect(formFrom(null)).toEqual(emptyRulebookForm())
  })
})

describe("rulebook states", () => {
  it("allows the same moves as the server", () => {
    expect(canEditRulebook("DRAFT") && canEditRulebook("CHANGES_ASKED")).toBe(true)
    expect(canEditRulebook("SENT") || canEditRulebook("APPROVED")).toBe(false)
    expect(canSendRulebook("DRAFT")).toBe(true)
    expect(canSendRulebook("SENT")).toBe(false)
    expect(canWithdrawRulebook("SENT")).toBe(true)
    expect(canWithdrawRulebook("DRAFT")).toBe(false)
    expect(canAgreeRulebook("SENT") && canAgreeRulebook("DRAFT") && canAgreeRulebook("CHANGES_ASKED")).toBe(true)
    expect(canAgreeRulebook("APPROVED") || canAgreeRulebook("SUPERSEDED")).toBe(false)
  })
  it("describes states and decisions in plain words", () => {
    expect(statusLabel("SENT")).toBe("Waiting for the client")
    expect(statusLabel("SUPERSEDED")).toBe("Replaced")
    const fmt = (d: string | null) => d ?? ""
    expect(decisionLine({ decidedAt: "14 Dec", decidedBy: "thandi@glow.co.za", decidedVia: "PORTAL" }, fmt)).toBe("Approved by thandi@glow.co.za in the portal, 14 Dec")
    expect(decisionLine({ decidedAt: "14 Dec", decidedBy: "Sipho", decidedVia: "STAFF" }, fmt)).toBe("Approved by Sipho (recorded by our staff), 14 Dec")
    expect(decisionLine({ decidedAt: null, decidedBy: null, decidedVia: null }, fmt)).toBe("")
  })
})
