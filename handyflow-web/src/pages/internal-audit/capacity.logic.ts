// Capacity planning screen: wording and input checks. The server decides.

export interface AllocationView { userId: string; name: string; days: number }
export interface EntryView { entryId: string; area: string; quarter: number | null; status: string; budgetDays: number | null; allocatedDays: number; load: string; allocations: AllocationView[] }
export interface AuditorView { userId: string; name: string; availableDays: number | null; note: string | null; allocatedDays: number; remainingDays: number | null; load: string }
export interface Totals { available: number; budgeted: number; allocated: number; overAllocated: number; unstaffed: number; withoutBudget: number }
export interface CapacityView { year: number; planExists: boolean; totals: Totals; auditors: AuditorView[]; entries: EntryView[] }

const AUDITOR_LABEL: Record<string, string> = { OK: "OK", FULL: "Nearly full", OVER: "Over-allocated", UNSET: "No capacity set" }
const ENTRY_LABEL: Record<string, string> = { NO_BUDGET: "No budget", UNSTAFFED: "Nobody allocated", UNDER: "Under-staffed", MATCHED: "Matched", OVER: "Over budget" }
export const auditorLoadLabel = (l: string) => AUDITOR_LABEL[l] ?? l
export const entryLoadLabel = (l: string) => ENTRY_LABEL[l] ?? l
/** Which loads need attention (shown in the warning colour). */
export const needsAttention = (l: string) => ["OVER", "UNSET", "UNSTAFFED", "UNDER", "NO_BUDGET"].includes(l)

export const fmtDays = (d: number | null | undefined) => (d == null ? "-" : Number.isInteger(d) ? String(d) : d.toFixed(1))

/** Null when the text is a valid number of whole or half days within the limit; empty is allowed only when {@code emptyOk}. */
export const daysInputProblem = (text: string, max: number, emptyOk = false): string | null => {
  const t = text.trim()
  if (t === "") return emptyOk ? null : "Enter a number of days."
  const n = Number(t)
  if (!Number.isFinite(n)) return "Enter a number of days."
  if (n < 0 || n > max) return `Days must be 0 to ${max}.`
  if ((n * 2) % 1 !== 0) return "Use whole or half days."
  return null
}
export const MAX_AVAILABLE = 366, MAX_BUDGET = 1000

export const totalsText = (t: Totals) => `${fmtDays(t.available)} days available, ${fmtDays(t.budgeted)} budgeted, ${fmtDays(t.allocated)} allocated`
export const warnings = (t: Totals): string[] => [
  t.overAllocated > 0 ? `${t.overAllocated} auditor${t.overAllocated === 1 ? " is" : "s are"} allocated more days than they have.` : "",
  t.unstaffed > 0 ? `${t.unstaffed} plan entr${t.unstaffed === 1 ? "y has" : "ies have"} a budget but nobody allocated.` : "",
  t.withoutBudget > 0 ? `${t.withoutBudget} plan entr${t.withoutBudget === 1 ? "y has" : "ies have"} no budget.` : "",
  t.budgeted > t.available && t.available > 0 ? `The plan budgets ${fmtDays(t.budgeted - t.available)} more days than the team has.` : "",
].filter(Boolean)
/** Users who are not yet in the capacity list, for the "add an auditor" select. */
export const addableUsers = <U extends { id: string }>(users: U[], v: CapacityView) => users.filter(u => !v.auditors.some(a => a.userId === u.id))
