// src/pages/hr/payrollJournal.logic.ts
//
// Posting a finalised pay run to Accounting. Off until the company turns it on and chooses an account for each line.
export interface JournalCodes { salaries: string | null; employerCost: string | null; paye: string | null; uif: string | null; sdl: string | null; netPay: string | null; deductions: string | null; eti: string | null }
export interface JournalSettings { enabled: boolean; codes: JournalCodes; setAt?: string | null; note?: string }
export interface JournalLine { label: string; accountCode: string; debit: number; credit: number }
export interface JournalPreview {
  payRunId: string; payRunNumber: string; payRunStatus: string; enabled: boolean; posted: boolean; entryNumber: string | null; postedAt: string | null
  lines: JournalLine[]; total: number | null; problem: string | null
}

export const canSetJournal = (permissions: string[]) => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")
export const canPostJournal = (permissions: string[]) => permissions.includes("PAYROLL_FINALISE")

export const FIELDS: { key: keyof JournalCodes; label: string; hint: string }[] = [
  { key: "salaries", label: "Salaries and wages (expense)", hint: "Earnings of the run" },
  { key: "employerCost", label: "Employer UIF and SDL (expense)", hint: "The employer's share" },
  { key: "paye", label: "PAYE payable", hint: "Owed to SARS" },
  { key: "uif", label: "UIF payable", hint: "Employee and employer share" },
  { key: "sdl", label: "SDL payable", hint: "Owed to SARS" },
  { key: "netPay", label: "Net pay owed to employees", hint: "Cleared when the bank payments are made" },
  { key: "deductions", label: "Deductions payable to others", hint: "Medical aid, pension, recoveries; only needed when a run has them" },
  { key: "eti", label: "ETI relief", hint: "Only needed when a run claims ETI" },
]

const blank = (c: string | null | undefined) => (c ?? "").trim()
export function codesOf(s: JournalCodes | undefined): Record<keyof JournalCodes, string> {
  return Object.fromEntries(FIELDS.map(f => [f.key, blank(s?.[f.key])])) as Record<keyof JournalCodes, string>
}

export function journalSettingsProblem(c: Record<keyof JournalCodes, string>, enabled: boolean, reason: string): string | null {
  for (const f of FIELDS) {
    const v = c[f.key].trim()
    if (v.length > 20 || /\s/.test(v)) return `${f.label}: an account code is at most 20 characters with no spaces.`
  }
  if (enabled) {
    const need = FIELDS.filter(f => !["deductions", "eti"].includes(f.key) && c[f.key].trim() === "")
    if (need.length > 0) return `Choose an account for: ${need.map(n => n.label).join(", ")}.`
  }
  return reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null
}

export const journalBody = (c: Record<keyof JournalCodes, string>, enabled: boolean, reason: string) =>
  ({ enabled, codes: Object.fromEntries(FIELDS.map(f => [f.key, c[f.key].trim() === "" ? null : c[f.key].trim()])), reason: reason.trim() })

export const sameCodes = (a: Record<keyof JournalCodes, string>, b: Record<keyof JournalCodes, string>) => FIELDS.every(f => a[f.key].trim() === b[f.key].trim())
