// What a draft claim would ask for while the person is still typing; the server works the same sums out again when it saves.
export interface ClaimLineRow { contractLineId: string; lineNumber: number; description: string; contractAmount: number; previousCumulative: number; cumulative: number }

const cents = (n: number) => Math.round((n + Number.EPSILON) * 100) / 100

export function liveTotals(rows: { cumulative: number }[], retentionPct: number, previousNet: number) {
  const gross = cents(rows.reduce((s, r) => s + (Number.isFinite(r.cumulative) ? r.cumulative : 0), 0))
  const retention = cents(gross * (retentionPct || 0) / 100)
  const net = cents(gross - retention)
  return { gross, retention, net, due: cents(net - previousNet) }
}

/** What is wrong with the typed amounts, one message per line, matching the server's checks. */
export function lineProblems(rows: ClaimLineRow[]): string[] {
  const out: string[] = []
  for (const r of rows) {
    if (!Number.isFinite(r.cumulative) || r.cumulative < 0) out.push(`Line ${r.lineNumber}: enter an amount of zero or more`)
    else if (r.cumulative > r.contractAmount) out.push(`Line ${r.lineNumber}: more than the contract amount`)
    else if (r.cumulative < r.previousCumulative) out.push(`Line ${r.lineNumber}: less than already claimed`)
  }
  return out
}
