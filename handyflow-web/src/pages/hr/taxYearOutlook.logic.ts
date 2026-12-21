// Words for the "tax tables for next year" warning on the payroll controls. The server decides whether to warn; this words it.

export interface TaxYearOutlook {
  currentYear: number; currentReady: boolean
  nextYear: number; nextReady: boolean
  nextStarts: string; daysUntilNextStarts: number; warn: boolean
}

/** "2028 (from 1 March 2027)" */
export function yearName(taxYear: number): string {
  return `${taxYear} (from 1 March ${taxYear - 1})`
}

/** The headline, or null when nothing needs doing. A missing current year is the more urgent of the two. */
export function outlookHeadline(o: TaxYearOutlook | undefined): string | null {
  if (!o || !o.warn) return null
  if (!o.currentReady) return `There are no approved tax tables for tax year ${yearName(o.currentYear)}. Pay runs for this period are refused until they are loaded and approved.`
  const days = o.daysUntilNextStarts
  const base = `Tax tables for tax year ${yearName(o.nextYear)} are not approved yet. Pay runs dated from 1 March ${o.nextYear - 1} will be refused until they are.`
  return days <= 0 ? base : `${base} That date is ${days} ${days === 1 ? "day" : "days"} away.`
}

/** Urgent when the current year is missing, or the next year starts within 14 days. */
export function outlookUrgent(o: TaxYearOutlook | undefined): boolean {
  return !!o && o.warn && (!o.currentReady || o.daysUntilNextStarts <= 14)
}
