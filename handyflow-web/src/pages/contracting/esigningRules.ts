// Agreements the law (ECTA Schedule 2) keeps out of electronic signing. Mirrors ESigningRules.java on the server, which is the one that
// blocks sending; this only lets the wizard warn early. Not legal advice.
export const LONG_LEASE_YEARS = 20

const TITLE_PHRASES = [
  'last will', 'will and testament', 'bill of exchange', 'bills of exchange',
  'sale of land', 'sale of immovable', 'sale of fixed property', 'alienation of land', 'deed of sale of land',
]

function addYears(iso: string, years: number): string | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso)
  if (!m) return null
  const d = new Date(Date.UTC(Number(m[1]) + years, Number(m[2]) - 1, Number(m[3])))
  return d.toISOString().slice(0, 10)
}

/** Why this cannot be signed electronically, or null. Dates are yyyy-mm-dd (empty text means not set). */
export function eSigningProblem(contractType: string, title: string, startDate: string, endDate: string): string | null {
  const t = (title ?? '').toLowerCase()
  if (TITLE_PHRASES.some(p => t.includes(p)))
    return 'This looks like an agreement the law does not allow to be signed electronically (a sale of land, a will or a bill of exchange). It must be signed on paper, or with an advanced electronic signature where the law allows one.'
  if ((contractType ?? '').trim().toUpperCase() === 'LEASE' && startDate && endDate) {
    const limit = addYears(startDate, LONG_LEASE_YEARS)
    if (limit && endDate > limit)
      return `A lease of land or buildings for more than ${LONG_LEASE_YEARS} years cannot be signed electronically. It must be signed on paper.`
  }
  return null
}
