// Numbers for the strip on top of the Contracting page, taken from the dashboard totals (every contract, not just the first page).
export interface DashboardTotals {
  statusCounts?: Record<string, number>
  totalContracts?: number
  activeValue?: number | string | null
}

export function bannerCounts(d: DashboardTotals | undefined) {
  const c = d?.statusCounts ?? {}
  return {
    signed: c.SIGNED ?? 0,
    pending: c.SENT ?? 0,
    drafts: c.DRAFT ?? 0,
    activeValue: Number(d?.activeValue) || 0,
    total: d?.totalContracts ?? Object.values(c).reduce((a, b) => a + b, 0),
  }
}
