// What the chart of accounts screen offers. The server decides and explains (AccountRules); this only decides which
// controls to show and how amounts read.

export interface AccountFacts { isSystem: boolean; active: boolean; openingBalance: number; debit: number; credit: number }

/** A balance as the books write it: debit minus credit, with Dr or Cr, and nothing for zero. */
export function balanceText(balance: number): string {
  const n = Math.round((balance ?? 0) * 100) / 100
  const abs = Math.abs(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  if (n === 0) return "R 0.00"
  return `R ${abs} ${n > 0 ? "Dr" : "Cr"}`
}

/** True when figures are on the account, as far as this screen can tell (the server also counts draft lines). */
export const hasFigures = (a: AccountFacts): boolean => a.openingBalance !== 0 || a.debit !== 0 || a.credit !== 0

/** The type can be offered for change only on a custom account with no figures. */
export const canChangeType = (a: AccountFacts): boolean => !a.isSystem && !hasFigures(a)

/** The code can be offered for change only on a custom account. */
export const canChangeCode = (a: AccountFacts): boolean => !a.isSystem

/** Switching off is offered for a custom account that is on. The server refuses a balance, drafts or a bank link. */
export const canDeactivate = (a: AccountFacts): boolean => !a.isSystem && a.active

export const canActivate = (a: AccountFacts): boolean => !a.active

/** The accounts to list: switched-off ones only when asked for. */
export function visible<T extends { active: boolean }>(accounts: T[], showInactive: boolean): T[] {
  return showInactive ? accounts : accounts.filter(a => a.active)
}
