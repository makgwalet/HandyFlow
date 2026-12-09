import { describe, expect, it } from "vitest"
import { failureText, nameOf, peopleToOffer, rolesLeftFor, teamSummary } from "./team.logic"

const team = [
  { id: "1", userId: "u1", userName: "Thandi Mokoena", role: "BOOKKEEPER" },
  { id: "2", userId: "u1", userName: "Thandi Mokoena", role: "REVIEWER" },
  { id: "3", userId: "u2", userName: null, role: "MANAGER" },
]

describe("client team", () => {
  it("does not offer a role the person already holds", () => {
    expect(rolesLeftFor("u1", team)).toEqual(["MANAGER"])
    expect(rolesLeftFor("u3", team)).toEqual(["BOOKKEEPER", "REVIEWER", "MANAGER"])
  })
  it("leaves out only people who hold every role", () => {
    const all = [...team, { id: "4", userId: "u1", userName: "Thandi Mokoena", role: "MANAGER" }]
    expect(peopleToOffer([{ id: "u1" }, { id: "u2" }], all).map(u => u.id)).toEqual(["u2"])
  })
  it("names a person whose account is gone", () => {
    expect(nameOf(team[2])).toBe("Former member of staff")
    expect(teamSummary([])).toBe("Nobody assigned")
    expect(teamSummary(team.slice(0, 1))).toBe("Thandi Mokoena (Bookkeeper)")
  })
  it("words a refused client plainly", () => {
    expect(failureText({ response: { data: { errorCode: "CLIENT_NOT_ASSIGNED" } } })).toBe("You are not assigned to this client.")
    expect(failureText({})).toBe("Something went wrong. Please try again.")
  })
})
