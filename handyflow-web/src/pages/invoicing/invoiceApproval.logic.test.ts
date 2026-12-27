import { describe, it, expect } from 'vitest'
import { approvalBanner, canDecide, readApproval, rejectReasonError } from './invoiceApproval.logic'

const view = (o: any = {}) => ({ status: 'PENDING', total: 25000, requestedBy: 'u1', requestedAt: null, decidedBy: null, decidedAt: null, reason: null, ...o })

describe('reading the server', () => {
  it('reads a request, and anything unclear means none', () => {
    expect(readApproval(view())?.status).toBe('PENDING')
    for (const raw of [null, undefined, {}, [], { status: 'MAYBE' }]) expect(readApproval(raw)).toBeNull()
  })
})

describe('banner on a draft', () => {
  it('says it is waiting', () => { expect(approvalBanner(readApproval(view()), 25000)?.text).toMatch(/Waiting for approval/) })
  it('says the invoice changed after the request, or after approval', () => {
    expect(approvalBanner(readApproval(view()), 26000)?.text).toMatch(/changed after approval was asked for/)
    expect(approvalBanner(readApproval(view({ status: 'APPROVED' })), 26000)?.text).toMatch(/changed after it was approved/)
  })
  it('gives the reason it was refused', () => {
    const b = approvalBanner(readApproval(view({ status: 'REJECTED', reason: 'Price is wrong' })), 25000)
    expect(b?.tone).toBe('bad'); expect(b?.text).toMatch(/Price is wrong/)
  })
  it('shows nothing when no approval was asked for', () => { expect(approvalBanner(null, 100)).toBeNull() })
})

describe('deciding', () => {
  it('is only possible while waiting and unchanged', () => {
    expect(canDecide(readApproval(view()), 25000)).toBe(true)
    expect(canDecide(readApproval(view()), 26000)).toBe(false)
    expect(canDecide(readApproval(view({ status: 'APPROVED' })), 25000)).toBe(false)
    expect(canDecide(null, 25000)).toBe(false)
  })
  it('a refusal needs a reason', () => { expect(rejectReasonError('no')).not.toBe(''); expect(rejectReasonError('Price is wrong')).toBe('') })
})
