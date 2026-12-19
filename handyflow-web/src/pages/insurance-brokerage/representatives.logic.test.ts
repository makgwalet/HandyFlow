import { describe, expect, it } from "vitest"
import { endProblem, expiryText, hoursText, nextMoves, repProblem, repRequest, statusLabel, trainingProblem, trainingRequest, voidProblem, windowProblem, yearlyHoursProblem } from "./representatives.logic"

const today = "2026-12-19"
const ok = { personName: "Thandi Dlamini", userId: "", roleTitle: "Adviser", reference: "", startDate: "2024-01-01", endDate: "" }

describe("checking a representative", () => {
  it("accepts a good one", () => {
    expect(repProblem(ok)).toBeNull()
    expect(repProblem({ ...ok, personName: "Th", roleTitle: "Ad", reference: "REF 1", endDate: "2024-01-01" })).toBeNull()
  })
  it("needs a name and role of sensible length", () => {
    expect(repProblem({ ...ok, personName: " " })).toBe("Enter the person's name")
    expect(repProblem({ ...ok, personName: "T" })).toBe("Enter the person's name")
    expect(repProblem({ ...ok, personName: "n".repeat(121) })).toBe("The name is too long")
    expect(repProblem({ ...ok, personName: "n".repeat(120) })).toBeNull()
    expect(repProblem({ ...ok, roleTitle: "A" })).toBe("Enter the role")
    expect(repProblem({ ...ok, roleTitle: "r".repeat(81) })).toBe("The role is too long")
    expect(repProblem({ ...ok, roleTitle: "r".repeat(80) })).toBeNull()
  })
  it("limits the reference and orders the dates", () => {
    expect(repProblem({ ...ok, reference: "r".repeat(61) })).toBe("The reference is too long")
    expect(repProblem({ ...ok, reference: "r".repeat(60) })).toBeNull()
    expect(repProblem({ ...ok, startDate: "" })).toBe("Enter the start date")
    expect(repProblem({ ...ok, endDate: "2023-12-31" })).toBe("The end date cannot be before the start date")
  })
  it("refuses identity numbers in any typed field", () => {
    const m = "Do not put identity numbers on a representative"
    expect(repProblem({ ...ok, personName: "8001015009087" })).toBe(m)
    expect(repProblem({ ...ok, roleTitle: "8001015009087" })).toBe(m)
    expect(repProblem({ ...ok, reference: "800101 5009 087" })).toBe(m)
  })
  it("sends blanks as null", () => {
    expect(repRequest({ ...ok, personName: " Thandi ", reference: " R1 " })).toEqual({ personName: "Thandi", userId: null, roleTitle: "Adviser", reference: "R1", startDate: "2024-01-01", endDate: null })
    expect(repRequest({ ...ok, userId: "u1", endDate: "2025-01-01" })).toMatchObject({ userId: "u1", endDate: "2025-01-01" })
  })
})

describe("moves", () => {
  it("offers the right next steps and none once ended", () => {
    expect(nextMoves("ACTIVE").map(m => m.to)).toEqual(["SUSPENDED", "ENDED"])
    expect(nextMoves("SUSPENDED").map(m => m.to)).toEqual(["ACTIVE", "ENDED"])
    expect(nextMoves("ENDED")).toEqual([])
  })
  it("needs a sensible end date", () => {
    expect(endProblem("", "2024-01-01", today)).toBe("Enter the end date")
    expect(endProblem("2023-12-31", "2024-01-01", today)).toBe("The end date cannot be before the start date")
    expect(endProblem("2026-12-20", "2024-01-01", today)).toBe("The end date cannot be in the future")
    expect(endProblem("2024-01-01", "2024-01-01", today)).toBeNull()
    expect(endProblem(today, "2024-01-01", today)).toBeNull()
  })
})

describe("training", () => {
  const t = { activity: "Product update", provider: "", completedOn: "2026-12-10", hours: "2.5" }
  it("accepts a good entry", () => {
    expect(trainingProblem(t, today)).toBeNull()
    expect(trainingProblem({ ...t, hours: "1000", completedOn: today }, today)).toBeNull()
  })
  it("checks each field", () => {
    expect(trainingProblem({ ...t, activity: "ab" }, today)).toBe("Say what the training was in a few words")
    expect(trainingProblem({ ...t, activity: "a".repeat(201) }, today)).toBe("The activity is too long")
    expect(trainingProblem({ ...t, provider: "p".repeat(121) }, today)).toBe("The provider is too long")
    expect(trainingProblem({ ...t, completedOn: "" }, today)).toBe("Enter the date it was completed")
    expect(trainingProblem({ ...t, completedOn: "2026-12-20" }, today)).toBe("The date completed cannot be in the future")
    for (const h of ["", "0", "-1", "abc"]) expect(trainingProblem({ ...t, hours: h }, today)).toBe("Enter the hours")
    expect(trainingProblem({ ...t, hours: "1001" }, today)).toBe("The hours are too many")
    expect(trainingProblem({ ...t, activity: "8001015009087" }, today)).toBe("Do not put identity numbers in a training entry")
    expect(trainingProblem({ ...t, provider: "8001015009087" }, today)).toBe("Do not put identity numbers in a training entry")
  })
  it("sends hours as a number", () => {
    expect(trainingRequest({ ...t, provider: " Acme " })).toEqual({ activity: "Product update", provider: "Acme", completedOn: "2026-12-10", hours: 2.5 })
    expect(trainingRequest(t).provider).toBeNull()
  })
  it("needs a reason to void", () => {
    expect(voidProblem("ab")).toBe("Say why in a few words")
    expect(voidProblem("x".repeat(501))).toBe("The reason is too long")
    expect(voidProblem("8001015009087")).toBe("Do not put identity numbers in a reason")
    expect(voidProblem("Wrong person")).toBeNull()
  })
})

describe("settings and wording", () => {
  it("keeps the window between 14 and 365 whole days", () => {
    expect(windowProblem("14")).toBeNull()
    expect(windowProblem("365")).toBeNull()
    for (const d of ["13", "366", "", "abc", "30.5"]) expect(windowProblem(d)).toBe("Choose between 14 and 365 days")
  })
  it("allows an empty yearly figure or a positive one", () => {
    expect(yearlyHoursProblem("")).toBeNull()
    expect(yearlyHoursProblem("0.5")).toBeNull()
    expect(yearlyHoursProblem("1000")).toBeNull()
    for (const h of ["0", "-1", "1001", "abc"]) expect(yearlyHoursProblem(h)).toBe("Enter hours above zero, or leave it empty")
  })
  it("words the end-date note and the hours", () => {
    expect(expiryText("PASSED", "2026-12-01")).toBe("End date passed (2026-12-01)")
    expect(expiryText("SOON", "2027-01-01")).toBe("Ends soon (2027-01-01)")
    expect(expiryText("", "2027-01-01")).toBe("")
    expect(hoursText(3, null)).toBe("3.00 h this year")
    expect(hoursText(3, 8)).toBe("3.00 h this year (company note: 8.00 h a year)")
    expect(statusLabel("SUSPENDED")).toBe("Suspended")
    expect(statusLabel("X")).toBe("X")
  })
})
