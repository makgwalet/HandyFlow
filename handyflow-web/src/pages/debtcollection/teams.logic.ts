// Debt Collection teams (case scope). Pure helpers.
export interface Team { id: string; name: string; active: boolean; memberIds: string[]; caseCount: number }

export const teamNameProblem = (name: string): string | null => {
  const n = name.trim()
  if (!n) return "Give the team a name"
  if (n.length > 100) return "Team name can be at most 100 characters"
  return null
}

export const toggleMember = (ids: string[], id: string): string[] => ids.includes(id) ? ids.filter(x => x !== id) : [...ids, id]

export const teamLabel = (t: Team): string => `${t.name}${t.active ? "" : " (switched off)"}`

export const teamName = (teams: Team[], id: string | null | undefined): string => id ? (teams.find(t => t.id === id)?.name ?? "Unknown team") : "No team"
