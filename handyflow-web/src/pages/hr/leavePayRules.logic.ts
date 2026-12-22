// Words and checks for the "Pay during leave" panel. The server holds the rules and refuses a bad one; this only avoids a click that would be refused.

export interface LeavePayRuleRow { leaveType: string; mode: "FULL" | "NONE" | "PERCENT"; percent: number | string | null; summary: string; chosen: boolean; setAt: string | null }
export interface LeavePayRuleForm { mode: string; percent: string; reason: string }

export const RULE_TYPE_LABEL: Record<string, string> = { MATERNITY: "Maternity leave", PATERNITY: "Paternity leave", STUDY: "Study leave", PARENTAL: "Parental leave" }
export const ruleTypeLabel = (t: string): string => RULE_TYPE_LABEL[t] ?? t

export const MODE_LABEL: Record<string, string> = { FULL: "Paid in full", NONE: "Not paid", PERCENT: "Paid at a percentage of pay" }

/** Only someone with payroll configuration access may change a rule. */
export const canSetLeavePay = (permissions: string[]): boolean => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")

/** The first problem with what was typed, or null. Messages match the server's. */
export function leavePayProblem(f: LeavePayRuleForm): string | null {
  if (!MODE_LABEL[f.mode]) return "Choose whether the leave is paid in full, not paid, or paid at a percentage."
  if (f.mode === "PERCENT") {
    const p = Number(f.percent.trim().replace(",", "."))
    if (f.percent.trim() === "" || Number.isNaN(p)) return "Enter the percentage of pay."
    if (p <= 0 || p >= 100) return "The percentage must be more than 0 and less than 100. Use \"not paid\" or \"paid in full\" at the ends."
  }
  if (f.reason.trim().length < 5) return "Give a reason for the change, so it can be explained later."
  return null
}

export function leavePayBody(f: LeavePayRuleForm) {
  return { mode: f.mode, percent: f.mode === "PERCENT" ? Number(f.percent.trim().replace(",", ".")) : null, reason: f.reason.trim() }
}

/** The form a row starts from. */
export function formFor(r: LeavePayRuleRow): LeavePayRuleForm {
  return { mode: r.mode, percent: r.mode === "PERCENT" && r.percent !== null ? String(Number(r.percent)) : "", reason: "" }
}

/** Whether the typed form is what is already saved, so Save can stay off. */
export function unchanged(r: LeavePayRuleRow, f: LeavePayRuleForm): boolean {
  if (f.mode !== r.mode) return false
  return f.mode !== "PERCENT" || Number(f.percent.trim().replace(",", ".")) === Number(r.percent)
}

export const NOT_CHOSEN_NOTE = "Not chosen yet: paid in full, as it always has been."
