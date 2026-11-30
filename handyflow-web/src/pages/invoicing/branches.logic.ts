// Branches: each has its own number series, and people can be limited to some of them.
export interface Branch { id: string; code: string; name: string; active: boolean; userIds: string[] }

export function readBranches(d: unknown): Branch[] {
  if (!Array.isArray(d)) return []
  return d.filter((b): b is Branch => !!b && typeof b.id === "string" && typeof b.code === "string" && typeof b.name === "string")
    .map(b => ({ id: b.id, code: b.code, name: b.name, active: b.active !== false, userIds: Array.isArray(b.userIds) ? b.userIds : [] }))
}

export const cleanCode = (s: string) => s.trim().toUpperCase()

export function codeError(s: string): string | null {
  return /^[A-Z0-9]{1,6}$/.test(cleanCode(s)) ? null : "The branch code must be 1 to 6 letters or digits, for example JHB."
}

export function nameError(s: string): string | null {
  if (!s.trim()) return "The branch needs a name."
  return s.trim().length > 100 ? "The branch name can be at most 100 characters." : null
}

/** Where the next number will look, for the company with this document code: ZETA-JHB-INV-00001. */
export const exampleNumber = (tenantCode: string, branchCode: string, typeCode = "INV") => `${tenantCode}-${cleanCode(branchCode)}-${typeCode}-00001`

/** The branches a new document may use. */
export const usable = (branches: Branch[]) => branches.filter(b => b.active)
