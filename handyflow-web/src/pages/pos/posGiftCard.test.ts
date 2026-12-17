import { describe, it, expect } from "vitest"
import { cardTenderProblem, adjustmentProblem, adjustmentStatusText, changeFor, parseChange, settingsFromForm, liabilityTrouble, methodLabel, parseAmount, sellProblem, statusText } from "./posGiftCard"

describe("parseAmount", () => {
  it("accepts a plain positive amount with at most two decimals", () => {
    expect(parseAmount("100")).toBe(100); expect(parseAmount("25.5")).toBe(25.5); expect(parseAmount("1 250.00")).toBe(1250); expect(parseAmount("0.01")).toBe(0.01)
  })
  it("refuses zero, negative, three decimals, text and empty", () => {
    for (const t of ["0", "0.00", "-5", "1.234", "abc", "", " ", "1e3", "1,250", "1250,00", "1,5", null, undefined]) expect(parseAmount(t as never)).toBeNull()
  })
})

describe("sellProblem", () => {
  it("passes a good cash sale and a good card sale", () => {
    expect(sellProblem("CASH", "100", "120", "")).toBeNull()
    expect(sellProblem("EFT", "100", "", "REF 9")).toBeNull()
  })
  it("says what is wrong, in the server's words", () => {
    expect(sellProblem("CHEQUE", "100", "", "")).toMatch(/cash, by card or by EFT/)
    expect(sellProblem("CASH", "0", "5", "")).toMatch(/more than zero/)
    expect(sellProblem("CASH", "100", "99.99", "")).toMatch(/less than the card's value/)
    expect(sellProblem("CASH", "100", "", "")).toMatch(/less than the card's value/)
    expect(sellProblem("CARD", "100", "", " ")).toMatch(/approval or reference/)
  })
  it("refuses a reference that looks like a card number", () => {
    expect(sellProblem("CARD", "100", "", "4111 1111 1111 1111")).toMatch(/card number/)
  })
})

describe("changeFor", () => {
  it("is exact to the cent and zero for non-cash or bad input", () => {
    expect(changeFor("CASH", "99.90", "100")).toBe(0.1)
    expect(changeFor("CASH", "100", "100")).toBe(0)
    expect(changeFor("CASH", "100", "50")).toBe(0)
    expect(changeFor("EFT", "100", "200")).toBe(0)
    expect(changeFor("CASH", "x", "200")).toBe(0)
  })
})

describe("statusText and labels", () => {
  it("explains a card in plain words", () => {
    expect(statusText({ status: "ACTIVE", spendable: true, problem: null })).toBe("Ready to spend")
    expect(statusText({ status: "EXPIRED", spendable: false, problem: "This card has expired" })).toBe("This card has expired")
    expect(statusText({ status: "PENDING", spendable: false, problem: null })).toBe("Not activated yet")
    expect(statusText({ status: "CANCELLED", spendable: false, problem: null })).toBe("Cancelled")
    expect(methodLabel("CARD")).toBe("Card machine")
  })
})

describe("liabilityTrouble", () => {
  it("is silent when the figures agree and loud when they do not", () => {
    expect(liabilityTrouble({ reconciliationDifference: "0.00", cardsOutOfBalance: 0 })).toBeNull()
    expect(liabilityTrouble({ reconciliationDifference: "0.01", cardsOutOfBalance: 0 })).toMatch(/differ by 0.01/)
    expect(liabilityTrouble({ reconciliationDifference: 0, cardsOutOfBalance: 2 })).toMatch(/2 card\(s\)/)
  })
})

const form = (over = {}) => ({ enabled: false, lockFailures: "", lockMinutes: "", maxSingle: "", maxDaily: "", expiryMonths: "", ...over })

describe("settingsFromForm", () => {
  it("turns blanks into none and numbers into numbers", () => {
    expect(settingsFromForm(form({ enabled: true, lockFailures: "5", lockMinutes: "15", maxSingle: "500", expiryMonths: "24" }))).toEqual({
      ok: true, value: { enabled: true, lockFailures: 5, lockMinutes: 15, maxSingle: 500, maxDaily: null, expiryMonths: 24 } })
    expect(settingsFromForm(form())).toMatchObject({ ok: true, value: { enabled: false, lockFailures: null, maxSingle: null } })
  })
  it("will not turn cards on without the lock numbers", () => {
    expect(settingsFromForm(form({ enabled: true, lockFailures: "5" }))).toMatchObject({ ok: false, problem: expect.stringMatching(/before turning gift cards on/) })
  })
  it("refuses nonsense in the server's words", () => {
    expect(settingsFromForm(form({ lockFailures: "0" }))).toMatchObject({ ok: false, problem: expect.stringMatching(/at least 1/) })
    expect(settingsFromForm(form({ lockFailures: "2.5" }))).toMatchObject({ ok: false })
    expect(settingsFromForm(form({ lockMinutes: "0" }))).toMatchObject({ ok: false, problem: expect.stringMatching(/1 minute/) })
    expect(settingsFromForm(form({ maxSingle: "0" }))).toMatchObject({ ok: false, problem: expect.stringMatching(/more than zero/) })
    expect(settingsFromForm(form({ maxDaily: "1,5" }))).toMatchObject({ ok: false })
    expect(settingsFromForm(form({ maxSingle: "600", maxDaily: "500" }))).toMatchObject({ ok: false, problem: expect.stringMatching(/above the daily limit/) })
    expect(settingsFromForm(form({ expiryMonths: "121" }))).toMatchObject({ ok: false, problem: expect.stringMatching(/1 and 120/) })
    expect(settingsFromForm(form({ expiryMonths: "120" }))).toMatchObject({ ok: true })
  })
})

describe("balance change requests", () => {
  it("reads a signed change and refuses zero, commas and three decimals", () => {
    expect(parseChange("20")).toBe(20); expect(parseChange("+20.5")).toBe(20.5); expect(parseChange("-20.00")).toBe(-20); expect(parseChange(" - 5 ")).toBe(-5)
    for (const t of ["0", "-0", "0.00", "", "abc", "1,5", "1.234", "--5"]) expect(parseChange(t)).toBeNull()
  })
  it("needs a reason of at most 200 characters", () => {
    expect(adjustmentProblem("-20", "Till error")).toBeNull()
    expect(adjustmentProblem("0", "x")).toMatch(/must not be zero/)
    expect(adjustmentProblem("5", "  ")).toMatch(/why/)
    expect(adjustmentProblem("5", "x".repeat(201))).toMatch(/200/)
  })
  it("says where a request stands", () => {
    expect(adjustmentStatusText("PENDING")).toMatch(/someone else/)
    expect(adjustmentStatusText("REJECTED")).toBe("Refused")
  })
})

describe("cardTenderProblem", () => {
  it("needs a code, and stops a card known to hold too little", () => {
    expect(cardTenderProblem("  ", 50, null)).toMatch(/Enter the gift card code/)
    expect(cardTenderProblem("GC-AAAA-AAAA-AAAA", 50, null)).toBeNull()
    expect(cardTenderProblem("GC-AAAA-AAAA-AAAA", 50, 50)).toBeNull()
    expect(cardTenderProblem("GC-AAAA-AAAA-AAAA", 50, 80)).toBeNull()
    expect(cardTenderProblem("GC-AAAA-AAAA-AAAA", 50, 49.99)).toMatch(/holds R 49.99, less than the total R 50.00/)
  })
})

import { cancelProblem, replaceProblem } from "./posGiftCard"
describe("cancelProblem / replaceProblem", () => {
  it("cancel needs a live card and a reason", () => {
    expect(cancelProblem("ACTIVE", "")).toMatch(/Say why/)
    expect(cancelProblem("CANCELLED", "x")).toMatch(/already cancelled/)
    expect(cancelProblem("EXPIRED", "x")).toMatch(/expired/)
    expect(cancelProblem("ACTIVE", "lost")).toBeNull()
  })
  it("replace needs an active, unexpired card with a balance and a reason", () => {
    const ok = { status: "ACTIVE", balance: 50, expiresAt: null }
    expect(replaceProblem(ok, "lost")).toBeNull()
    expect(replaceProblem(ok, " ")).toMatch(/Say why/)
    expect(replaceProblem({ ...ok, status: "INACTIVE" }, "x")).toMatch(/active/)
    expect(replaceProblem({ ...ok, balance: "0" }, "x")).toMatch(/nothing left/)
    expect(replaceProblem({ ...ok, expiresAt: "2020-01-01T00:00:00Z" }, "x")).toMatch(/expired/)
  })
})
