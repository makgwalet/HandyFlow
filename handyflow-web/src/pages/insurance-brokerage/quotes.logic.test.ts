import { describe, expect, it } from "vitest"
import { AMOUNT_MAX, declineProblem, expired, labelOf, LINES, lowestPremiumKeys, moveBody, nextMoves, productProblem, quoteBody, quoteProblem, quotesEditable, requestProblem, requestsLine, validityText } from "./quotes.logic"

const today = "2026-12-19"
const q = { insurerId: "i1", productId: "", premium: "1850", frequency: "MONTHLY", excess: "5000", sumInsured: "1200000", receivedOn: "2026-12-10", validUntil: "2027-01-10", limits: "", exclusions: "", conditions: "", benefits: "", adviserNote: "" }

describe("products and requests", () => {
  it("checks a product", () => {
    expect(productProblem("Comprehensive", "MOTOR", "")).toBeNull()
    expect(productProblem("A", "MOTOR", "")).toBe("Enter the product name")
    expect(productProblem("n".repeat(101), "MOTOR", "")).toBe("The product name is too long")
    expect(productProblem("n".repeat(100), "MOTOR", "")).toBeNull()
    expect(productProblem("Comprehensive", "", "")).toBe("Choose a type of cover")
    expect(productProblem("Comprehensive", "MOTOR", "n".repeat(501))).toBe("The note is too long")
    expect(productProblem("8001015009087", "MOTOR", "")).toBe("Do not put identity numbers on a product")
    expect(productProblem("Comprehensive", "MOTOR", "8001015009087")).toBe("Do not put identity numbers on a product")
  })
  it("checks a request", () => {
    const r = { clientId: "c1", lineOfBusiness: "MOTOR", description: "2021 delivery van" }
    expect(requestProblem(r)).toBeNull()
    expect(requestProblem({ ...r, clientId: "" })).toBe("Choose the client")
    expect(requestProblem({ ...r, lineOfBusiness: "" })).toBe("Choose a type of cover")
    expect(requestProblem({ ...r, description: "ab" })).toBe("Say what is to be insured in a few words")
    expect(requestProblem({ ...r, description: "abc" })).toBeNull()
    expect(requestProblem({ ...r, description: "d".repeat(301) })).toBe("The description is too long")
    expect(requestProblem({ ...r, description: "8001015009087" })).toBe("Do not put identity numbers in a quote request")
  })
  it("offers every type of cover the server accepts", () => {
    expect(LINES.map(l => l[0])).toEqual(["MOTOR", "PROPERTY", "HOME", "EQUIPMENT", "COMMERCIAL_ASSET", "LIABILITY", "OTHER"])
    expect(labelOf(LINES, "HOME")).toBe("Home")
    expect(labelOf(LINES, "X")).toBe("X")
  })
})

describe("checking a quote", () => {
  it("accepts a good one", () => {
    expect(quoteProblem(q, today, true)).toBeNull()
    expect(quoteProblem({ ...q, excess: "", sumInsured: "", validUntil: "", premium: "0.01", receivedOn: today }, today, true)).toBeNull()
  })
  it("needs the insurer only when adding", () => {
    expect(quoteProblem({ ...q, insurerId: "" }, today, true)).toBe("Choose the insurer")
    expect(quoteProblem({ ...q, insurerId: "" }, today, false)).toBeNull()
  })
  it("needs a positive premium within the limit and a frequency", () => {
    for (const p of ["", "0", "-1", "abc"]) expect(quoteProblem({ ...q, premium: p }, today, true)).toBe("Enter the premium")
    expect(quoteProblem({ ...q, premium: String(AMOUNT_MAX) }, today, true)).toBeNull()
    expect(quoteProblem({ ...q, premium: String(AMOUNT_MAX + 1) }, today, true)).toBe("The premium is too large")
    expect(quoteProblem({ ...q, frequency: "" }, today, true)).toBe("Choose a premium frequency")
  })
  it("checks the optional figures", () => {
    expect(quoteProblem({ ...q, excess: "-1" }, today, true)).toBe("The excess must be 0 or more")
    expect(quoteProblem({ ...q, excess: "0" }, today, true)).toBeNull()
    expect(quoteProblem({ ...q, sumInsured: "0" }, today, true)).toBe("The sum insured must be above 0")
  })
  it("checks the dates", () => {
    expect(quoteProblem({ ...q, receivedOn: "" }, today, true)).toBe("Enter the date the quote was received")
    expect(quoteProblem({ ...q, receivedOn: "2026-12-20" }, today, true)).toBe("The date received cannot be in the future")
    expect(quoteProblem({ ...q, validUntil: "2026-12-09" }, today, true)).toBe("The quote cannot be valid until before it was received")
    expect(quoteProblem({ ...q, validUntil: "2026-12-10" }, today, true)).toBeNull()
  })
  it("limits and screens the notes", () => {
    expect(quoteProblem({ ...q, limits: "l".repeat(501) }, today, true)).toBe("A note is too long")
    expect(quoteProblem({ ...q, limits: "l".repeat(500) }, today, true)).toBeNull()
    expect(quoteProblem({ ...q, adviserNote: "n".repeat(501) }, today, true)).toBe("A note is too long")
    for (const k of ["exclusions", "conditions", "benefits"]) {
      expect(quoteProblem({ ...q, [k]: "x".repeat(1001) }, today, true)).toBe("A note is too long")
      expect(quoteProblem({ ...q, [k]: "x".repeat(1000) }, today, true)).toBeNull()
    }
    for (const k of ["limits", "exclusions", "conditions", "benefits", "adviserNote"]) expect(quoteProblem({ ...q, [k]: "8001015009087" }, today, true)).toBe("Do not put identity numbers in a quote")
  })
  it("sends numbers and nulls", () => {
    expect(quoteBody(q)).toEqual({ insurerId: "i1", productId: null, premium: 1850, frequency: "MONTHLY", excess: 5000, sumInsured: 1200000, receivedOn: "2026-12-10", validUntil: "2027-01-10", limits: null, exclusions: null, conditions: null, benefits: null, adviserNote: null })
    expect(quoteBody({ ...q, excess: "", sumInsured: "", validUntil: "", productId: "p1", limits: " L " })).toMatchObject({ excess: null, sumInsured: null, validUntil: null, productId: "p1", limits: "L" })
  })
})

describe("steps", () => {
  it("lets quotes change only while submitted or received", () => {
    expect(quotesEditable("SUBMITTED")).toBe(true)
    expect(quotesEditable("RECEIVED")).toBe(true)
    for (const s of ["REQUESTED", "PRESENTED", "ACCEPTED", "DECLINED", "EXPIRED"]) expect(quotesEditable(s)).toBe(false)
  })
  it("offers the right next moves", () => {
    expect(nextMoves("REQUESTED").map(m => m.to)).toEqual(["SUBMITTED", "DECLINED", "EXPIRED"])
    expect(nextMoves("SUBMITTED").map(m => m.to)).toEqual(["RECEIVED", "DECLINED", "EXPIRED"])
    expect(nextMoves("RECEIVED").map(m => m.to)).toEqual(["PRESENTED", "DECLINED", "EXPIRED"])
    expect(nextMoves("PRESENTED").map(m => m.to)).toEqual(["ACCEPTED", "DECLINED", "EXPIRED"])
    for (const s of ["ACCEPTED", "DECLINED", "EXPIRED"]) expect(nextMoves(s)).toEqual([])
    expect(nextMoves("PRESENTED")[0].needs).toBe("quote")
    expect(nextMoves("PRESENTED")[1].needs).toBe("note")
    expect(nextMoves("REQUESTED")[0].needs).toBeNull()
  })
  it("needs a note to decline", () => {
    expect(declineProblem("ab")).toBe("Say why in a few words")
    expect(declineProblem("x".repeat(501))).toBe("The note is too long")
    expect(declineProblem("8001015009087")).toBe("Do not put identity numbers in a note")
    expect(declineProblem("Went elsewhere")).toBeNull()
  })
  it("sends only what the move needs", () => {
    expect(moveBody("ACCEPTED", "q1", "ignored")).toEqual({ status: "ACCEPTED", quoteId: "q1", note: null })
    expect(moveBody("DECLINED", "q1", " Went elsewhere ")).toEqual({ status: "DECLINED", quoteId: null, note: "Went elsewhere" })
    expect(moveBody("SUBMITTED", "q1", "n")).toEqual({ status: "SUBMITTED", quoteId: null, note: null })
  })
})

describe("comparing", () => {
  it("marks the lowest premium within a frequency, ties included", () => {
    const keys = lowestPremiumKeys([{ id: "a", premium: 1850, frequency: "MONTHLY" }, { id: "b", premium: 1620, frequency: "MONTHLY" }, { id: "c", premium: 1620, frequency: "MONTHLY" }])
    expect([...keys].sort()).toEqual(["b", "c"])
  })
  it("does not compare different frequencies or a lone quote", () => {
    expect(lowestPremiumKeys([{ id: "a", premium: 1850, frequency: "MONTHLY" }, { id: "b", premium: 9000, frequency: "ANNUAL" }]).size).toBe(0)
    expect(lowestPremiumKeys([{ id: "a", premium: 1850, frequency: "MONTHLY" }]).size).toBe(0)
    expect(lowestPremiumKeys([]).size).toBe(0)
  })
  it("compares each frequency on its own and reads numbers numerically", () => {
    const keys = lowestPremiumKeys([
      { id: "a", premium: 900, frequency: "MONTHLY" }, { id: "b", premium: 1000, frequency: "MONTHLY" },
      { id: "c", premium: 9000, frequency: "ANNUAL" }, { id: "d", premium: 10000, frequency: "ANNUAL" }])
    expect([...keys].sort()).toEqual(["a", "c"])
    expect([...lowestPremiumKeys([{ key: "x", premium: Number("100"), frequency: "QUARTERLY" }, { key: "y", premium: Number("99.5"), frequency: "QUARTERLY" }])]).toEqual(["y"])
  })
  it("words validity and the list line", () => {
    expect(validityText(null, today)).toBe("No validity date")
    expect(validityText("2026-12-18", today)).toBe("Expired 2026-12-18")
    expect(validityText(today, today)).toBe(`Valid until ${today}`)
    expect(expired("2026-12-18", today)).toBe(true)
    expect(expired(today, today)).toBe(false)
    expect(expired(null, today)).toBe(false)
    expect(requestsLine([])).toBe("No quote requests to show.")
    expect(requestsLine([{ status: "ACCEPTED" }])).toBe("Every quote request here has an outcome.")
    expect(requestsLine([{ status: "RECEIVED" }])).toBe("1 quote request is still open.")
    expect(requestsLine([{ status: "REQUESTED" }, { status: "PRESENTED" }, { status: "EXPIRED" }])).toBe("2 quote requests are still open.")
  })
})
