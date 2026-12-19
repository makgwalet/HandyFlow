import { describe, expect, it } from "vitest"
import { emptyLead, leadProblem, leadRequest, lostProblem, pipelineLine, statusLabel } from "./leads.logic"

const ok = { ...emptyLead, name: "Acme Fleet", leadType: "COMMERCIAL" }

describe("checking a lead", () => {
  it("accepts a name and a type", () => expect(leadProblem(ok)).toBeNull())
  it("accepts full details", () => expect(leadProblem({ ...ok, email: "a@b.co", phone: "+27 82 123-4567", source: "Referral", interest: "Fleet", expectedPremium: "1500.50", notes: "Met at expo" })).toBeNull())
  it("needs a name", () => {
    expect(leadProblem({ ...ok, name: " " })).toBe("Enter the name of the person or business")
    expect(leadProblem({ ...ok, name: "x".repeat(201) })).toBe("The name is too long")
  })
  it("needs a known type", () => expect(leadProblem({ ...ok, leadType: "OTHER" })).toBe("Choose whether this is an individual or a business"))
  it("checks email and phone", () => {
    expect(leadProblem({ ...ok, email: "not an email" })).toBe("Enter a valid email address")
    expect(leadProblem({ ...ok, email: "a@@b.co" })).toBe("Enter a valid email address")
    expect(leadProblem({ ...ok, phone: "abc" })).toBe("Enter a valid phone number")
    expect(leadProblem({ ...ok, phone: "1".repeat(31) })).toBe("Enter a valid phone number")
    expect(leadProblem({ ...ok, phone: "1".repeat(30) })).toBeNull()
  })
  it("limits lengths", () => {
    expect(leadProblem({ ...ok, source: "s".repeat(41) })).toBe("The source is too long")
    expect(leadProblem({ ...ok, source: "s".repeat(40) })).toBeNull()
    expect(leadProblem({ ...ok, interest: "i".repeat(201) })).toBe("What they are interested in is too long")
    expect(leadProblem({ ...ok, notes: "n".repeat(1001) })).toBe("The notes are too long")
  })
  it("refuses identity numbers in the name, interest or notes", () => {
    expect(leadProblem({ ...ok, notes: "id 8001015009087" })).toBe("Do not put identity numbers on a lead")
    expect(leadProblem({ ...ok, name: "8001015009087" })).toBe("Do not put identity numbers on a lead")
    expect(leadProblem({ ...ok, interest: "800101 5009 087" })).toBe("Do not put identity numbers on a lead")
    expect(leadProblem({ ...ok, notes: "policy 123456789012" })).toBeNull()
  })
  it("checks the premium", () => {
    expect(leadProblem({ ...ok, expectedPremium: "-1" })).toBe("Enter a premium of zero or more")
    expect(leadProblem({ ...ok, expectedPremium: "abc" })).toBe("Enter a premium of zero or more")
    expect(leadProblem({ ...ok, expectedPremium: "0" })).toBeNull()
  })
  it("sends trimmed values and nulls for blanks", () => {
    expect(leadRequest({ ...ok, name: " Acme ", expectedPremium: "100" })).toEqual({ name: "Acme", leadType: "COMMERCIAL", contactName: null, email: null, phone: null, source: null, interest: null, expectedPremium: 100, notes: null })
    expect(leadRequest(ok).expectedPremium).toBeNull()
  })
})

describe("lost reason", () => {
  it("needs a short reason", () => {
    expect(lostProblem("no")).toBe("Say why in a few words")
    expect(lostProblem("Went elsewhere")).toBeNull()
    expect(lostProblem("x".repeat(501))).toBe("The reason is too long")
    expect(lostProblem("id 8001015009087")).toBe("Do not put identity numbers in a reason")
  })
})

describe("pipeline line", () => {
  it("says when nothing is open", () => expect(pipelineLine([{ status: "WON", expectedPremium: 5 }])).toBe("No open leads."))
  it("counts and totals only open leads", () => {
    expect(pipelineLine([{ status: "OPEN", expectedPremium: 1000 }, { status: "OPEN", expectedPremium: null }, { status: "LOST", expectedPremium: 9999 }])).toContain("2 open leads, about R")
    expect(pipelineLine([{ status: "OPEN", expectedPremium: null }])).toBe("1 open lead.")
  })
  it("labels statuses", () => expect(statusLabel("WON")).toBe("Won"))
})
