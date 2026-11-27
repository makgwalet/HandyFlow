import type { AccessRow, AccessStatus } from "../../types/payEmployeeAccess.types"

export const ACCESS_LABEL: Record<AccessStatus, string> = {
  NONE: "Not invited", INVITED: "Invite sent", ACTIVE: "Signed up", REVOKED: "Switched off", LOCKED: "Locked after wrong tries",
}

/** What the bureau can do for a row. An employee needs an email and an ID or passport number on file before an invite can be sent. */
export function rowActions(r: AccessRow): { canInvite: boolean; inviteLabel: string; canRevoke: boolean; problem: string | null } {
  const problem = !r.email ? "Add an email address for this employee first." : !r.hasIdNumber ? "Add an ID or passport number for this employee first." : null
  const live = r.status === "INVITED" || r.status === "ACTIVE"
  return {
    canInvite: problem === null && r.status !== "ACTIVE",
    inviteLabel: r.status === "INVITED" || r.status === "LOCKED" ? "Send again" : "Invite",
    canRevoke: live,
    problem: r.status === "ACTIVE" ? null : problem,
  }
}

export const MIN_PASSWORD = 10

/** What is wrong with the sign-up form, or null. The server checks the same things again. */
export function registerProblem(f: { idLast4: string; password: string; confirm: string }): string | null {
  if (f.idLast4.trim().length !== 4) return "Enter the last 4 characters of your ID or passport number."
  if (f.password.length < MIN_PASSWORD) return `Your password needs at least ${MIN_PASSWORD} characters.`
  if (f.password !== f.confirm) return "The two passwords don't match."
  return null
}

export function bankFormProblem(f: { bankName: string; accountNumber: string; branchCode: string }): string | null {
  if (!f.bankName.trim()) return "Enter the name of the bank."
  if (!/^\d{6,17}$/.test(f.accountNumber.trim())) return "The account number must be 6 to 17 digits."
  if (!/^\d{6}$/.test(f.branchCode.trim())) return "The branch code must be 6 digits."
  return null
}

export const releasePeriodLabel = (period: string, taxYear: number) =>
  `${period === "INTERIM" ? "Interim (first half)" : "Annual"} ${taxYear - 1}/${taxYear}`
