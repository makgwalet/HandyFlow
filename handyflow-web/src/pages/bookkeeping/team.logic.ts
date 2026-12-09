// Who works on a client: the choices and wording on the team panel.
export const ROLE_LABEL: Record<string, string> = { BOOKKEEPER: "Bookkeeper", REVIEWER: "Reviewer", MANAGER: "Manager" }

export type Assignment = { id: string; userId: string; userName: string | null; role: string }

/** Roles this person does not already hold on the client, so the same one is not offered twice. */
export function rolesLeftFor(userId: string, team: { userId: string; role: string }[]): string[] {
  const held = new Set(team.filter(a => a.userId === userId).map(a => a.role))
  return Object.keys(ROLE_LABEL).filter(r => !held.has(r))
}

/** People not yet on the client in every role are still worth listing; only those holding all three are left out. */
export function peopleToOffer<T extends { id: string }>(users: T[], team: { userId: string; role: string }[]): T[] {
  return users.filter(u => rolesLeftFor(u.id, team).length > 0)
}

export const nameOf = (a: { userName: string | null }) => a.userName?.trim() || "Former member of staff"

export function failureText(err: any): string {
  const code = err?.response?.data?.errorCode ?? err?.response?.data?.code
  if (code === "CLIENT_NOT_ASSIGNED") return "You are not assigned to this client."
  return err?.response?.data?.message ?? "Something went wrong. Please try again."
}

/** One line for the clients table: who is on the client. */
export function teamSummary(team: Assignment[]): string {
  if (team.length === 0) return "Nobody assigned"
  return team.map(a => `${nameOf(a)} (${ROLE_LABEL[a.role] ?? a.role})`).join(", ")
}
