// src/api/bankAccounts.ts
//
// Module seam step 3 (audit F8): the tenant's bank accounts as a shared service.
// Invoicing, AP and Expenses read from /api/v1/bank-accounts, which works with or
// without the Accounting module. Accounting's own screens still use
// /api/v1/accounting/bank-accounts (closed accounts, transactions, ledger links).
import { apiClient } from './client'

export const BANK_ACCOUNTS_URL = '/api/v1/bank-accounts'

export interface BankAccountOption {
  id: string
  bankName: string
  accountName: string
  accountNumber?: string
  branchCode?: string | null
  accountType?: string | null
  currency?: string | null
  currentBalance?: number | null
  active?: boolean
  /** The ledger account this bank account is linked to. Only Accounting tenants have one. */
  accountId?: string | null
}

export async function fetchBankAccounts(): Promise<BankAccountOption[]> {
  const r = await apiClient.get(BANK_ACCOUNTS_URL)
  const d = r.data?.data ?? r.data
  return Array.isArray(d) ? d : (d?.content ?? [])
}

/**
 * Accounts a payment can be recorded against. With Accounting, an account must be
 * linked to the ledger so the payment journal can post. Without Accounting nothing
 * posts, so every active account will do.
 */
export function usableForPayments<T extends { active?: boolean; accountId?: string | null }>(
  rows: readonly T[], accountingOn: boolean,
): T[] {
  return rows.filter(b => b.active !== false && (!accountingOn || !!b.accountId))
}
