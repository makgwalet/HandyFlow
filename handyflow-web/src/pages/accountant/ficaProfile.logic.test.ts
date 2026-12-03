import { describe, it, expect } from "vitest"
import { personDraftProblem, normaliseCountry, accountableText } from "./ficaProfile.logic"

describe("fica profile helpers", () => {
  const today = "2026-12-03"
  it("accepts an unchecked person", () => expect(personDraftProblem("UNKNOWN", "", "", "", today)).toBe(""))
  it("needs a status", () => expect(personDraftProblem("", "", "", "", today)).toBe("Choose a PEP status."))
  it("needs a method and a date", () => {
    expect(personDraftProblem("NOT_PEP", "", "2026-12-01", "", today)).toBe("Say how this was checked.")
    expect(personDraftProblem("NOT_PEP", "OTHER", "", "", today)).toBe("Give the date it was checked.")
  })
  it("rejects a future date", () => expect(personDraftProblem("NOT_PEP", "OTHER", "2026-12-04", "", today)).toMatch(/future/))
  it("needs a note for a PEP but not for a clear check", () => {
    expect(personDraftProblem("FOREIGN_PEP", "OTHER", today, " ", today)).toMatch(/note/)
    expect(personDraftProblem("FOREIGN_PEP", "OTHER", today, "Minister", today)).toBe("")
    expect(personDraftProblem("NOT_PEP", "PUBLIC_SOURCES", today, "", today)).toBe("")
  })
  it("normalises country", () => {
    expect(normaliseCountry(" za ")).toBe("ZA")
    expect(normaliseCountry("ZAF")).toBe("")
    expect(normaliseCountry("")).toBe("")
  })
  it("states the accountable institution position", () => {
    expect(accountableText(null)).toMatch(/Not yet confirmed/)
    expect(accountableText(true)).toMatch(/is an accountable/)
    expect(accountableText(false)).toMatch(/is not an accountable/)
  })
})
