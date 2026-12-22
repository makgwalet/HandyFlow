// src/pages/hr/equity.logic.ts
//
// The Employment Equity workforce profile on screen. The server counts; this is the wording, the column headings and the download.
export interface EquityRow { level: string; label: string; counts: Record<string, number>; total: number; disabled: number }
export interface EquityProfile { asOf: string; columns: string[]; rows: EquityRow[]; peopleWithoutLevel: number; peopleNotRecorded: number; notes: string[] }
export interface EquityPerson { employeeId: string; employeeName: string; jobTitle: string | null; department: string | null; level: string | null }

export const canSeeProfile = (permissions: string[]) =>
  permissions.includes("HR_SENSITIVE_READ") && (permissions.includes("HR_REPORT_READ") || permissions.includes("HR_MANAGE"))
export const canSetLevels = (permissions: string[]) => permissions.includes("HR_MANAGE")

const RACE: Record<string, string> = { AFRICAN: "African", COLOURED: "Coloured", INDIAN: "Indian", WHITE: "White" }
export function columnLabel(code: string): string {
  if (code === "NOT_RECORDED") return "Not recorded"
  if (code.startsWith("FOREIGN_")) return `Foreign national, ${code.endsWith("MALE") && !code.endsWith("FEMALE") ? "male" : "female"}`
  const [race, sex] = code.split("_")
  return `${RACE[race] ?? race}, ${sex === "MALE" ? "male" : "female"}`
}

export const PROFILE_NOTE = "A worksheet from what HR has recorded, not an Employment Equity form. Check who counts and the level wording with your equity adviser."

/** The profile as spreadsheet rows. Text that starts like a formula is neutralised. */
export function profileCsv(p: EquityProfile): string {
  const cell = (v: string | number) => {
    let s = String(v)
    if (s !== "" && "=+-@\t".includes(s[0]) && typeof v === "string") s = "'" + s
    return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
  }
  const head = ["Occupational level", ...p.columns.map(columnLabel), "Total", "Of whom with a disability"]
  const lines = [head, ...p.rows.map(r => [r.label, ...p.columns.map(c => r.counts[c] ?? 0), r.total, r.disabled])]
  return "\uFEFF" + lines.map(l => l.map(cell).join(",")).join("\r\n") + "\r\n"
}

export const profileFileName = (asOf: string) => `equity-profile-${asOf}.csv`
