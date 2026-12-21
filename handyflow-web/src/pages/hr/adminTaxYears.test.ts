// Tests for the platform-admin tax-year screen's logic. They live here because the admin app has no test runner.
import { describe, it, expect } from 'vitest'
import { approveBlock, blankForm, fromDraft, latestApproved, startingPoint, toRequest, yearToEnter, type TaxYear } from '../../../../handyflow-admin/src/pages/taxyears/taxYears.logic'

const year = (over: Partial<TaxYear> = {}): TaxYear => ({
  taxYear: 2027, label: '2026/27', status: 'APPROVED',
  brackets: [{ from: 0, to: 245100, baseTax: 0, ratePercent: 18 }, { from: 245100, to: null, baseTax: 44118, ratePercent: 26 }],
  primaryRebate: 17820, secondaryRebate: 9765, tertiaryRebate: 3249, uifMonthlyCeiling: 17712, uifRateEmployee: 0.01, uifRateEmployer: 0.01,
  sdlRate: 0.01, sdlThreshold: 500000, retirementCapAmount: 430000, retirementCapPct: 0.275, travelTaxablePct: 0.8,
  mtcTaxpayer: 376, mtcFirstDependant: 376, mtcAdditional: 254, sourceNote: 'SARS pages, 21 Oct 2026', preparedBy: null, preparedAt: null,
  approvedBy: null, approvedAt: null, approvalNote: null, problems: [], ...over,
})

describe('starting point', () => {
  it("copies last year's figures but leaves the source note empty", () => {
    const f = startingPoint(year(), 2028)
    expect(f.taxYear).toBe('2028')
    expect(f.primaryRebate).toBe('17820')
    expect(f.brackets[1]).toEqual({ from: '245100', to: '', baseTax: '44118', ratePercent: '26' })
    expect(f.sourceNote).toBe('')
  })
  it('keeps the note when carrying on with a saved draft', () => {
    expect(fromDraft(year({ status: 'DRAFT', taxYear: 2028, sourceNote: 'SARS, read 1 Mar 2027' })).sourceNote).toBe('SARS, read 1 Mar 2027')
  })
})

describe('turning the form into a request', () => {
  it('accepts a complete form and sends an open top bracket as null', () => {
    const r = toRequest({ ...startingPoint(year(), 2028), sourceNote: 'SARS rates of tax, read 1 Mar 2027' })
    expect(r.ok).toBe(true)
    if (r.ok) {
      expect((r.request.brackets as { to: number | null }[])[1].to).toBeNull()
      expect(r.request.taxYear).toBe(2028)
      expect(r.request.uifRateEmployee).toBe(0.01)
    }
  })
  it('names every figure that is not a plain number instead of sending zero', () => {
    const f = { ...startingPoint(year(), 2028), sourceNote: 'SARS rates of tax, read 1 Mar 2027' }
    f.primaryRebate = '17 820,00'; f.sdlRate = 'one percent'; f.brackets[0].ratePercent = ''
    const r = toRequest(f)
    expect(r.ok).toBe(false)
    if (!r.ok) {
      expect(r.errors).toContain('Primary rebate must be a number.')
      expect(r.errors).toContain('SDL rate must be a number.')
      expect(r.errors).toContain('Bracket 1 rate must be a number.')
    }
  })
  it('allows spaces inside a number and refuses a comma', () => {
    const f = { ...startingPoint(year(), 2028), sourceNote: 'SARS rates of tax, read 1 Mar 2027' }
    f.uifMonthlyCeiling = '17 712'
    expect(toRequest(f).ok).toBe(true)
    f.uifMonthlyCeiling = '17,712'
    expect(toRequest(f).ok).toBe(false)
  })
  it('needs a source and a whole-number year', () => {
    const f = startingPoint(year(), 2028)
    const r = toRequest(f)
    expect(r.ok).toBe(false)
    if (!r.ok) expect(r.errors).toContain('Say where the figures came from (the SARS page and the date it was read).')
    const short = toRequest({ ...f, sourceNote: 'SARS' })
    expect(short.ok).toBe(false)
    expect(toRequest({ ...f, sourceNote: 'SARS 2027.' }).ok).toBe(true)
    const bad = toRequest({ ...f, taxYear: '20x8', sourceNote: 'SARS rates of tax, read 1 Mar 2027' })
    expect(bad.ok).toBe(false)
    expect(blankForm(2028).brackets.length).toBe(1)
  })
})

describe('which year to enter', () => {
  it('offers the year after the current one, and skips years already entered', () => {
    expect(yearToEnter([{ taxYear: 2027 }], new Date(2026, 11, 21))).toBe(2028)
    expect(yearToEnter([{ taxYear: 2027 }, { taxYear: 2028 }], new Date(2026, 11, 21))).toBe(2029)
    // from 1 March the current year is the next one
    expect(yearToEnter([{ taxYear: 2028 }], new Date(2027, 2, 1))).toBe(2029)
    expect(yearToEnter([], new Date(2027, 2, 1))).toBe(2029)
    expect(yearToEnter([], new Date(2027, 1, 28))).toBe(2028)
  })
  it('picks the newest approved year', () => {
    expect(latestApproved([year({ taxYear: 2026 }), year({ taxYear: 2027 }), year({ taxYear: 2028, status: 'DRAFT' })])!.taxYear).toBe(2027)
    expect(latestApproved([year({ status: 'DRAFT' })])).toBeUndefined()
  })
})

describe('approving', () => {
  const draft = year({ status: 'DRAFT', taxYear: 2028, preparedBy: 'a1' })
  it('is allowed for a second administrator on a clean draft', () => {
    expect(approveBlock(draft, 'b2')).toBeNull()
  })
  it('is blocked for the person who entered it', () => {
    expect(approveBlock(draft, 'a1')).toContain('second administrator')
  })
  it('is blocked while there are problems, for an approved year, and when nobody is signed in', () => {
    expect(approveBlock({ ...draft, problems: ['x'] }, 'b2')).toContain('Fix the problems')
    expect(approveBlock(year(), 'b2')).toContain('already approved')
    expect(approveBlock(draft, undefined)).toContain('could not be identified')
  })
})
