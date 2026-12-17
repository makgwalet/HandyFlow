import { describe, it, expect } from "vitest"
import { changeFor, liabilityTrouble, methodLabel, parseAmount, sellProblem, statusText } from "./posGiftCard"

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
