// T6: takings by tax class, sales less refunds. Read-only. Not a VAT return.

export interface TaxLine { taxClass: string; label: string; net: number | string; vat: number | string; gross: number | string }
export interface TaxClasses {
  from: string; to: string; timeZone: string; lines: TaxLine[]; total: TaxLine
  transactionVat: number | string; transactionTotal: number | string; vatDifference: number | string; totalDifference: number | string
  notes: string[]
}

/** The line above the table. It names the gap between the lines and the sales when there is one, so a tidy table is not trusted blindly. */
export function gapText(r: Pick<TaxClasses, "vatDifference" | "totalDifference">): string | null {
  const v = Number(r.vatDifference), t = Number(r.totalDifference)
  if (Math.abs(v) < 0.005 && Math.abs(t) < 0.005) return null
  return `The sales themselves differ from the lines by R${t.toFixed(2)} in total and R${v.toFixed(2)} in VAT (for example a sale-level discount). Ask an accountant before relying on the split.`
}

/** True when some takings have no recorded class, so the split is incomplete. */
export function hasUnrecorded(r: Pick<TaxClasses, "lines">): boolean {
  return r.lines.some((l) => l.taxClass === "NOT_RECORDED" && (Number(l.gross) !== 0 || Number(l.vat) !== 0))
}
