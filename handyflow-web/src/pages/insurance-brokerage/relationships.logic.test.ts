import { describe, expect, it } from "vitest"
import { labelFor, memberLine, personProblem, PERSON_ROLES, reachLine } from "./relationships.logic"

const ok = { fullName: "Thandi M", role: "DIRECTOR", email: "", phone: "", preferredChannel: "", notes: "" }

describe("person details", () => {
  it("accepts a name and a role alone", () => expect(personProblem(ok)).toBeNull())
  it("needs a name and a known role", () => {
    expect(personProblem({ ...ok, fullName: "  " })).toBe("Enter the person's name")
    expect(personProblem({ ...ok, role: "BOSS" })).toBe("Choose how this person relates to the client")
  })
  it("checks email and phone only when given", () => {
    expect(personProblem({ ...ok, email: "a@b.co.za", phone: "+27 82 123 4567" })).toBeNull()
    expect(personProblem({ ...ok, email: "a@b" })).toBe("Enter a valid email address")
    expect(personProblem({ ...ok, email: "a b@c.com" })).toBe("Enter a valid email address")
    expect(personProblem({ ...ok, phone: "call me" })).toBe("Enter a valid phone number")
    expect(personProblem({ ...ok, phone: "1".repeat(31) })).toBe("Enter a valid phone number")
  })
  it("offers every role the server accepts", () => expect(PERSON_ROLES.map(r => r[0]).sort()).toEqual(
    ["AUTHORISED_REPRESENTATIVE", "BENEFICIAL_OWNER", "CONTACT", "DEPENDANT", "DIRECTOR", "OTHER", "PARTNER", "SHAREHOLDER", "SPOUSE", "TRUSTEE"]))
})

describe("wording", () => {
  it("labels roles and falls back to Other", () => {
    expect(labelFor(PERSON_ROLES, "SPOUSE")).toBe("Spouse or partner")
    expect(labelFor(PERSON_ROLES, "???")).toBe("Other")
  })
  it("joins how to reach a person", () => {
    expect(reachLine({ email: "a@b.co", phone: "082", preferredChannel: "WHATSAPP" })).toBe("a@b.co · 082 · prefers whatsapp")
    expect(reachLine({})).toBe("")
  })
  it("names a group member with its role", () => expect(memberLine({ clientName: "Mokoena Pty", memberRole: "HOLDING_COMPANY" })).toBe("Mokoena Pty (holding company)"))
})
