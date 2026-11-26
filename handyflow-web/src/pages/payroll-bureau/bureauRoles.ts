// The four named bureau roles and how a user's bureau permissions are classified. Pure, so it can be tested.
export interface BureauRoleTemplate { key: string; label: string; roleName: string; permissions: string[]; summary: string }

export const BUREAU_ROLES: BureauRoleTemplate[] = [
  { key: "CONSULTANT", label: "Consultant", roleName: "BUREAU_CONSULTANT", permissions: ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE"],
    summary: "Runs the payroll: loads employees, calculates runs, files returns. Cannot approve a run." },
  { key: "REVIEWER", label: "Reviewer", roleName: "BUREAU_REVIEWER", permissions: ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_APPROVE"],
    summary: "Checks and approves runs and employee changes. Cannot change payroll data." },
  { key: "MANAGER", label: "Bureau manager", roleName: "BUREAU_MANAGER", permissions: ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE", "PAYROLLBUREAU_APPROVE"],
    summary: "Does the consultant's and the reviewer's work. A run still needs a second person to approve it." },
  { key: "ADMINISTRATOR", label: "Administrator", roleName: "ADMIN", permissions: ["PAYROLLBUREAU_READ", "PAYROLLBUREAU_MANAGE", "PAYROLLBUREAU_APPROVE", "PAYROLLBUREAU_ADMIN"],
    summary: "Everything, including activating clients with onboarding incomplete and approving for any client. This is HandyFlow's own ADMIN role, which carries every module." },
]

export type BureauAccess = { kind: "NONE" } | { kind: "CUSTOM"; permissions: string[] } | { kind: "ROLE"; role: BureauRoleTemplate }

export function bureauPermissions(all: string[] | undefined): string[] {
  return [...new Set((all ?? []).filter(p => p.startsWith("PAYROLLBUREAU_")))].sort()
}

export function classifyAccess(all: string[] | undefined): BureauAccess {
  const mine = bureauPermissions(all)
  if (mine.length === 0) return { kind: "NONE" }
  const hit = BUREAU_ROLES.find(r => r.permissions.length === mine.length && [...r.permissions].sort().every((p, i) => p === mine[i]))
  return hit ? { kind: "ROLE", role: hit } : { kind: "CUSTOM", permissions: mine }
}

export const accessLabel = (a: BureauAccess) => (a.kind === "NONE" ? "No access" : a.kind === "CUSTOM" ? "Custom" : a.role.label)

/** Does the tenant's role carry exactly the template's bureau permissions? */
export function roleMatches(template: BureauRoleTemplate, rolePermissions: string[] | undefined): boolean {
  const mine = bureauPermissions(rolePermissions)
  return template.permissions.length === mine.length && [...template.permissions].sort().every((p, i) => p === mine[i])
}
