// Rules for the tax-year screen. The server checks everything again; this keeps typing mistakes off the wire and words the results.

export interface Bracket { from: number | string; to: number | string | null; baseTax: number | string; ratePercent: number | string }

export interface TaxYear {
  taxYear: number; label: string; status: 'DRAFT' | 'APPROVED'
  brackets: Bracket[]
  primaryRebate: number; secondaryRebate: number; tertiaryRebate: number
  uifMonthlyCeiling: number; uifRateEmployee: number; uifRateEmployer: number; sdlRate: number; sdlThreshold: number
  retirementCapAmount: number; retirementCapPct: number; travelTaxablePct: number
  mtcTaxpayer: number; mtcFirstDependant: number; mtcAdditional: number
  sourceNote: string; preparedBy: string | null; preparedAt: string | null; approvedBy: string | null; approvedAt: string | null; approvalNote: string | null
  problems: string[]
}

export interface BracketForm { from: string; to: string; baseTax: string; ratePercent: string }

export interface TaxYearForm {
  taxYear: string; brackets: BracketForm[]
  primaryRebate: string; secondaryRebate: string; tertiaryRebate: string
  uifMonthlyCeiling: string; uifRateEmployee: string; uifRateEmployer: string; sdlRate: string; sdlThreshold: string
  retirementCapAmount: string; retirementCapPct: string; travelTaxablePct: string
  mtcTaxpayer: string; mtcFirstDependant: string; mtcAdditional: string
  sourceNote: string
}

const s = (n: unknown) => (n == null ? '' : String(n))

export function blankForm(taxYear: number): TaxYearForm {
  return {
    taxYear: String(taxYear), brackets: [{ from: '0', to: '', baseTax: '0', ratePercent: '' }],
    primaryRebate: '', secondaryRebate: '', tertiaryRebate: '', uifMonthlyCeiling: '', uifRateEmployee: '', uifRateEmployer: '', sdlRate: '', sdlThreshold: '',
    retirementCapAmount: '', retirementCapPct: '', travelTaxablePct: '', mtcTaxpayer: '', mtcFirstDependant: '', mtcAdditional: '', sourceNote: '',
  }
}

/** Last year's figures as a starting point. The source note is left empty on purpose: it must be written for the new year. */
export function startingPoint(prev: TaxYear, taxYear: number): TaxYearForm {
  return {
    taxYear: String(taxYear),
    brackets: prev.brackets.map(b => ({ from: s(b.from), to: s(b.to), baseTax: s(b.baseTax), ratePercent: s(b.ratePercent) })),
    primaryRebate: s(prev.primaryRebate), secondaryRebate: s(prev.secondaryRebate), tertiaryRebate: s(prev.tertiaryRebate),
    uifMonthlyCeiling: s(prev.uifMonthlyCeiling), uifRateEmployee: s(prev.uifRateEmployee), uifRateEmployer: s(prev.uifRateEmployer),
    sdlRate: s(prev.sdlRate), sdlThreshold: s(prev.sdlThreshold), retirementCapAmount: s(prev.retirementCapAmount),
    retirementCapPct: s(prev.retirementCapPct), travelTaxablePct: s(prev.travelTaxablePct), mtcTaxpayer: s(prev.mtcTaxpayer),
    mtcFirstDependant: s(prev.mtcFirstDependant), mtcAdditional: s(prev.mtcAdditional), sourceNote: '',
  }
}

/** A saved draft, to carry on editing it. */
export function fromDraft(d: TaxYear): TaxYearForm {
  return { ...startingPoint(d, d.taxYear), sourceNote: d.sourceNote ?? '' }
}

const NUMBER = /^-?\d+(\.\d+)?$/
function num(v: string): number | null { const t = v.trim().replace(/\s/g, ''); return NUMBER.test(t) ? Number(t) : null }

export type Parsed = { ok: true; request: Record<string, unknown> } | { ok: false; errors: string[] }

/** Turns the typed form into the request. A figure that is not a plain number is named, never turned into zero. */
export function toRequest(f: TaxYearForm): Parsed {
  const errors: string[] = []
  const year = num(f.taxYear)
  if (year == null || !Number.isInteger(year)) errors.push('Enter the tax year as the year it ends, for example 2028.')
  const field = (label: string, v: string): number => {
    const n = num(v)
    if (n == null) { errors.push(`${label} must be a number.`); return 0 }
    return n
  }
  const brackets = f.brackets.map((b, i) => ({
    from: field(`Bracket ${i + 1} from`, b.from),
    to: b.to.trim() === '' ? null : field(`Bracket ${i + 1} to`, b.to),
    baseTax: field(`Bracket ${i + 1} base tax`, b.baseTax),
    ratePercent: field(`Bracket ${i + 1} rate`, b.ratePercent),
  }))
  const request = {
    taxYear: year ?? 0, brackets,
    primaryRebate: field('Primary rebate', f.primaryRebate), secondaryRebate: field('Secondary rebate', f.secondaryRebate), tertiaryRebate: field('Tertiary rebate', f.tertiaryRebate),
    uifMonthlyCeiling: field('UIF monthly ceiling', f.uifMonthlyCeiling), uifRateEmployee: field('Employee UIF rate', f.uifRateEmployee), uifRateEmployer: field('Employer UIF rate', f.uifRateEmployer),
    sdlRate: field('SDL rate', f.sdlRate), sdlThreshold: field('SDL threshold', f.sdlThreshold),
    retirementCapAmount: field('Retirement cap amount', f.retirementCapAmount), retirementCapPct: field('Retirement cap percentage', f.retirementCapPct),
    travelTaxablePct: field('Taxable share of travel allowance', f.travelTaxablePct),
    mtcTaxpayer: field('Medical credit for the member', f.mtcTaxpayer), mtcFirstDependant: field('Medical credit for the first dependant', f.mtcFirstDependant),
    mtcAdditional: field('Medical credit for each additional dependant', f.mtcAdditional),
    sourceNote: f.sourceNote.trim(),
  }
  if (request.sourceNote.length < 10) errors.push('Say where the figures came from (the SARS page and the date it was read).')
  return errors.length ? { ok: false, errors } : { ok: true, request }
}

/** The year to offer first: the earliest year after the current one that is not entered yet. */
export function yearToEnter(years: { taxYear: number }[], today: Date): number {
  const current = today.getMonth() >= 2 ? today.getFullYear() + 1 : today.getFullYear()
  let y = current + 1
  while (years.some(x => x.taxYear === y)) y++
  return y
}

/** The newest approved year, the best starting point for the next. */
export function latestApproved(years: TaxYear[]): TaxYear | undefined {
  return years.filter(y => y.status === 'APPROVED').sort((a, b) => b.taxYear - a.taxYear)[0]
}

/** Why this administrator may not approve a draft, or null when they may. The server enforces the same rule. */
export function approveBlock(year: TaxYear, me: string | undefined): string | null {
  if (year.status !== 'DRAFT') return 'This year is already approved.'
  if (year.problems.length > 0) return 'Fix the problems listed before this year can be approved.'
  if (!me) return 'You could not be identified.'
  if (year.preparedBy && year.preparedBy === me) return 'You entered this year, so a second administrator must approve it.'
  return null
}
