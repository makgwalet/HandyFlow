// src/pages/hr/costing.logic.ts
//
// Cost centres and pay groups. Nobody has either until payroll configurers set them up; a person with neither is treated as before.
export const COSTING_NOTE =
  "A person with no cost centre or pay group is treated as before. A pay run limited to a pay group pays only that group's members. " +
  "A move applies to pay runs calculated from now on; runs already calculated keep their cost centres. Cost centres and pay groups are switched off, never deleted."

export interface CostCentre { id: string; code: string; name: string; active: boolean }
export interface PayGroup { id: string; name: string; active: boolean }
export interface CostedPerson { employeeId: string; employeeName: string; costCentreId: string | null; costCentre: string | null; payGroupId: string | null; payGroup: string | null; setAt?: string }
export interface CostingView { costCentres: CostCentre[]; payGroups: PayGroup[]; people: CostedPerson[]; note?: string }

export const canSetUpCosting = (permissions: string[]) => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")

export function costCentreProblem(code: string, name: string): string | null {
  const c = code.trim()
  if (c === "") return "Give the cost centre a code."
  if (c.length > 20) return "A cost centre code is at most 20 characters."
  if (!/^[A-Za-z0-9._-]+$/.test(c)) return "A cost centre code may hold letters, digits, dash, underscore and dot only."
  if (name.trim() === "") return "Give it a name."
  if (name.trim().length > 100) return "The name is too long (100 characters at most)."
  return null
}

export function payGroupProblem(name: string): string | null {
  if (name.trim() === "") return "Give it a name."
  return name.trim().length > 100 ? "The name is too long (100 characters at most)." : null
}

export function assignProblem(employeeId: string, reason: string): string | null {
  if (!employeeId) return "Choose the employee."
  return reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null
}

export const assignBody = (costCentreId: string, payGroupId: string, reason: string) =>
  ({ costCentreId: costCentreId === "" ? null : costCentreId, payGroupId: payGroupId === "" ? null : payGroupId, reason: reason.trim() })

/** The pay groups that may be chosen for a new run: only those in use. */
export const usableGroups = (v: CostingView | undefined | null): PayGroup[] => (v && Array.isArray(v.payGroups) ? v.payGroups.filter(g => g.active) : [])
