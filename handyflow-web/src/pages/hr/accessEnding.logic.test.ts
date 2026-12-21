import { describe, expect, it } from "vitest"
import { endingHeadline, endingUrgent, lossText, type AccessEnding } from "./accessEnding.logic"

const role = (n: number) => ({ roleId: "r" + n, roleName: "Role " + n, usersInRole: n, loses: ["read"] })
const base: AccessEnding = { endsOn: "2026-12-31", stillOpen: true, daysLeft: 10, peopleAffected: 3, roles: [role(1), role(2)] }

describe("lossText", () => {
  it("joins words", () => {
    expect(lossText(["read"])).toBe("see pay runs")
    expect(lossText(["read", "prepare"])).toBe("see pay runs and calculate pay runs")
    expect(lossText(["read", "prepare", "export"])).toBe("see pay runs, calculate pay runs and export EMP201 and other statutory files")
  })
  it("keeps a word it does not know and handles none", () => {
    expect(lossText(["fly"])).toBe("fly")
    expect(lossText([])).toBe("")
  })
})

describe("endingHeadline", () => {
  it("is null when the server sent no list", () => { expect(endingHeadline({} as AccessEnding)).toBeNull(); expect(endingUrgent({} as AccessEnding)).toBe(false) })
  it("is null with no roles", () => expect(endingHeadline({ ...base, roles: [] })).toBeNull())
  it("counts roles, people and days", () => {
    expect(endingHeadline(base)).toBe("2 roles (3 people) lose payroll access in 10 days unless a payroll permission is added.")
    expect(endingHeadline({ ...base, daysLeft: 1, peopleAffected: 1, roles: [role(1)] })).toBe("1 role (1 person) lose payroll access in 1 day unless a payroll permission is added.")
  })
  it("says today on the last day and past tense after it", () => {
    expect(endingHeadline({ ...base, daysLeft: 0 })).toContain("after today")
    expect(endingHeadline({ ...base, stillOpen: false, daysLeft: -3 })).toBe("2 roles (3 people) lost payroll access because it came only from the old permissions.")
  })
})

describe("endingUrgent", () => {
  it("is urgent at 14 days or fewer and after the date", () => {
    expect(endingUrgent({ ...base, daysLeft: 14 })).toBe(true)
    expect(endingUrgent({ ...base, daysLeft: 15 })).toBe(false)
    expect(endingUrgent({ ...base, stillOpen: false, daysLeft: -1 })).toBe(true)
    expect(endingUrgent({ ...base, stillOpen: false, daysLeft: 400 })).toBe(true)
  })
  it("is not urgent with nothing to lose", () => expect(endingUrgent({ ...base, roles: [], daysLeft: 1 })).toBe(false))
})
