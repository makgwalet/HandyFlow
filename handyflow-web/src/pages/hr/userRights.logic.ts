// Words for the "roles that no longer reach HR" panel. The server works out the list; this only turns it into sentences.

export interface UserRightsRole { roleId: string; roleName: string; usersInRole: number; loses: string[] }
export interface UserRightsReview { peopleAffected: number; roles: UserRightsRole[] }

const WORDS: Record<string, string> = { list: "see the employee register", manage: "add or change employee records" }

/** "see the employee register and add or change employee records". An unknown word is shown as it is, never dropped. */
export function userRightsLossText(loses: string[]): string {
  const parts = (loses ?? []).map(l => WORDS[l] ?? l)
  if (parts.length <= 1) return parts.join("")
  return `${parts.slice(0, -1).join(", ")} and ${parts[parts.length - 1]}`
}

/** The headline for the panel, or null when no role is affected. */
export function userRightsHeadline(r: UserRightsReview | undefined): string | null {
  if (!r || !Array.isArray(r.roles) || r.roles.length === 0) return null
  const roles = `${r.roles.length} ${r.roles.length === 1 ? "role" : "roles"}`
  const people = `${r.peopleAffected} ${r.peopleAffected === 1 ? "person" : "people"}`
  return `${roles} (${people}) no longer reach HR, because they only had the general user permissions.`
}

/** Who may see the panel: the people who can change roles or manage HR. */
export function canSeeUserRights(permissions: string[]): boolean {
  return permissions.includes("HR_MANAGE") || permissions.includes("ROLE_MANAGE")
}
