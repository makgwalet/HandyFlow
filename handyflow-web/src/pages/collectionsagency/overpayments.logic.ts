// Pure helpers for showing overpaid debtor accounts.
export const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)

export interface OverpaidAccount { id: string; clientId: string; debtorName: string; accountReference: string | null; overpaidAmount: number }

/** Only accounts with a real excess, for one client, largest first. */
export function forClient(rows: OverpaidAccount[], clientId: string): OverpaidAccount[] {
  return rows.filter(r => r.clientId === clientId && (r.overpaidAmount ?? 0) > 0).sort((a, b) => b.overpaidAmount - a.overpaidAmount)
}

export function overpaidTotal(rows: OverpaidAccount[]): number {
  return rows.reduce((s, r) => s + Math.round((r.overpaidAmount ?? 0) * 100), 0) / 100
}
