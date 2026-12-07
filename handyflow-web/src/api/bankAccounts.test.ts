import { describe, expect, it } from 'vitest'
import { usableForPayments } from './bankAccounts'

const rows = [
  { id: 'linked', active: true, accountId: 'gl1' },
  { id: 'unlinked', active: true, accountId: null },
  { id: 'closed', active: false, accountId: 'gl3' },
  { id: 'unknown' },
]

describe('usableForPayments (seam step 3)', () => {
  it('with Accounting, needs a ledger link so the payment journal can post', () => {
    expect(usableForPayments(rows, true).map(r => r.id)).toEqual(['linked'])
  })
  it('without Accounting, any active account will do', () => {
    expect(usableForPayments(rows, false).map(r => r.id)).toEqual(['linked', 'unlinked', 'unknown'])
  })
})
