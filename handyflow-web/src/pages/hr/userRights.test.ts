import { describe, it, expect } from "vitest"
import { canSeeUserRights, userRightsHeadline, userRightsLossText } from "./userRights.logic"

describe("roles that no longer reach HR", () => {
  it("words what a role loses", () => {
    expect(userRightsLossText(["list"])).toBe("see the employee register")
    expect(userRightsLossText(["list", "manage"])).toBe("see the employee register and add or change employee records")
    expect(userRightsLossText(["other"])).toBe("other")
    expect(userRightsLossText([])).toBe("")
  })
  it("says nothing when no role is affected or the data is missing", () => {
    expect(userRightsHeadline(undefined)).toBeNull()
    expect(userRightsHeadline({ peopleAffected: 0, roles: [] })).toBeNull()
    expect(userRightsHeadline({ peopleAffected: 1, roles: undefined as never })).toBeNull()
  })
  it("counts roles and people with the right singular and plural", () => {
    const one = { roleId: "a", roleName: "Clerk", usersInRole: 1, loses: ["list"] }
    expect(userRightsHeadline({ peopleAffected: 1, roles: [one] })).toBe("1 role (1 person) no longer reach HR, because they only had the general user permissions.")
    expect(userRightsHeadline({ peopleAffected: 5, roles: [one, { ...one, roleId: "b" }] })).toBe("2 roles (5 people) no longer reach HR, because they only had the general user permissions.")
  })
  it("shows the panel to HR managers and role admins only", () => {
    expect(canSeeUserRights(["HR_MANAGE"])).toBe(true)
    expect(canSeeUserRights(["ROLE_MANAGE"])).toBe(true)
    expect(canSeeUserRights(["HR_READ", "USER_UPDATE"])).toBe(false)
    expect(canSeeUserRights([])).toBe(false)
  })
})
