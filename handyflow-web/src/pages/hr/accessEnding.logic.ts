// Words for the "who loses payroll access" panel. The server works out the list; this only turns it into sentences.

export interface EndingRole { roleId: string; roleName: string; usersInRole: number; loses: string[] }
export interface AccessEnding { endsOn: string; stillOpen: boolean; daysLeft: number; peopleAffected: number; roles: EndingRole[] }

const WORDS: Record<string, string> = { read: "see pay runs", prepare: "calculate pay runs", export: "export EMP201 and other statutory files" }

/** "see pay runs and calculate pay runs". An unknown word is shown as it is, never dropped. */
export function lossText(loses: string[]): string {
  const parts = (loses ?? []).map(l => WORDS[l] ?? l)
  if (parts.length <= 1) return parts.join("")
  return `${parts.slice(0, -1).join(", ")} and ${parts[parts.length - 1]}`
}

/** The headline for the panel, or null when there is nothing to say. */
export function endingHeadline(e: AccessEnding): string | null {
  if (!Array.isArray(e.roles) || e.roles.length === 0) return null
  const roles = `${e.roles.length} ${e.roles.length === 1 ? "role" : "roles"}`
  const people = `${e.peopleAffected} ${e.peopleAffected === 1 ? "person" : "people"}`
  if (!e.stillOpen) return `${roles} (${people}) lost payroll access because it came only from the old permissions.`
  if (e.daysLeft <= 0) return `${roles} (${people}) lose payroll access after today unless a payroll permission is added.`
  return `${roles} (${people}) lose payroll access in ${e.daysLeft} ${e.daysLeft === 1 ? "day" : "days"} unless a payroll permission is added.`
}

/** Urgent when 14 days or fewer are left, or the date has passed. */
export function endingUrgent(e: AccessEnding): boolean {
  return Array.isArray(e.roles) && e.roles.length > 0 && (!e.stillOpen || e.daysLeft <= 14)
}
