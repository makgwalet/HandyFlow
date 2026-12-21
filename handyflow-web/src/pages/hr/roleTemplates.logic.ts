// Words and rules for the "Starting roles" panel. The server holds the templates and creates the role; this only words the result.

export interface RoleTemplate { key: string; name: string; description: string; permissions: string[]; alreadyAdded: boolean }
export interface RoleTemplateConflict { a: string; b: string; why: string }
export interface RoleTemplates { templates: RoleTemplate[]; conflicts: RoleTemplateConflict[] }
export interface RoleAdded { roleId: string; name: string; permissions: string[]; missing: string[] }

/** Only a role admin may add one; HR managers may look. */
export function canAddRoleTemplate(permissions: string[]): boolean {
  return permissions.includes("ROLE_MANAGE")
}

/** What to tell the person after a role was added. Always says nobody has the role yet. */
export function addedMessage(r: RoleAdded): string {
  const base = `"${r.name}" was added with ${r.permissions.length} ${r.permissions.length === 1 ? "permission" : "permissions"}. Nobody has it yet: give it to people on the Roles screen.`
  const missing = Array.isArray(r.missing) ? r.missing : []
  return missing.length === 0 ? base : `${base} These permissions do not exist here and were left out: ${missing.join(", ")}.`
}

/** The label for a permission list: "HR_READ, HR_MANAGE". */
export function permissionList(permissions: string[]): string {
  return (permissions ?? []).join(", ")
}
