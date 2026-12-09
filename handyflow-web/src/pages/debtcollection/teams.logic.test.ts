import { describe, it, expect } from "vitest"
import { teamNameProblem, toggleMember, teamLabel, teamName, type Team } from "./teams.logic"

const t = (o: Partial<Team> = {}): Team => ({ id: "t1", name: "Retail", active: true, memberIds: [], caseCount: 0, ...o })

describe("teams.logic", () => {
  it("needs a name of a sensible length", () => {
    expect(teamNameProblem("  ")).toBeTruthy()
    expect(teamNameProblem("x".repeat(101))).toBeTruthy()
    expect(teamNameProblem("Retail")).toBeNull()
  })
  it("toggles a member in and out", () => {
    expect(toggleMember([], "a")).toEqual(["a"])
    expect(toggleMember(["a", "b"], "a")).toEqual(["b"])
  })
  it("labels a switched-off team", () => {
    expect(teamLabel(t())).toBe("Retail")
    expect(teamLabel(t({ active: false }))).toBe("Retail (switched off)")
  })
  it("names a case's team", () => {
    expect(teamName([t()], null)).toBe("No team")
    expect(teamName([t()], "t1")).toBe("Retail")
    expect(teamName([t()], "zz")).toBe("Unknown team")
  })
})
