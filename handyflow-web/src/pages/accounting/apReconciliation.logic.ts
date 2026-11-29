/**
 * Accounts Payable (2010) in the ledger against the open supplier bills the AP aging adds up (audit section 5: no
 * sub-ledger reconciliation to 2010). The ledger holds payables as a credit, so the amount owed is minus its
 * debit-minus-credit balance. Pure.
 */

export interface ApReconciliation {
  ledgerOwed: number
  billsOwed: number
  /** Ledger minus bills. */
  difference: number
  matches: boolean
  hints: string[]
}

const cents = (n: number) => Math.round(n * 100)

export function compareAp(ledgerBalance: number | null | undefined, billsOwed: number | null | undefined): ApReconciliation {
  const ledgerOwed = -(ledgerBalance ?? 0) || 0   // `|| 0` turns -0 into 0
  const bills = billsOwed ?? 0
  const diffCents = cents(ledgerOwed) - cents(bills)
  const hints: string[] = []
  if (diffCents > 0) hints.push("The ledger says more is owed than the bills show: a bill may be approved in the ledger but not counted as outstanding, a payment may be recorded on the bill but not posted, or a manual journal was posted to Accounts Payable")
  if (diffCents < 0) hints.push("The ledger says less is owed than the bills show: an approved bill may not have been posted to the ledger, or a manual journal reduced Accounts Payable")
  return { ledgerOwed, billsOwed: bills, difference: diffCents / 100, matches: diffCents === 0, hints }
}

/** The payables account's balance from the chart-of-accounts balances list: null when there is no such account or the list cannot be read. */
export function payablesBalance(accounts: { accountCode: string; balance: number }[] | null | undefined): number | null {
  const a = (accounts ?? []).find(x => x.accountCode === "2010")
  return a ? a.balance : null
}
