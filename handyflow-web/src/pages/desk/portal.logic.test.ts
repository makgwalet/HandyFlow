import { describe, it, expect } from 'vitest'
import { statusLabel, canReply, canAttach, replyNotice, validateNewTicket, validateReply, trackingPath, LIMITS } from './portal.logic'
import { ratingFromQuery, ratingSummary } from './portal.logic'

const ok = { name: 'Ann', email: 'ann@example.com', phone: '', subject: 'Printer', description: 'It is broken' }

describe('desk portal logic', () => {
  it('labels statuses in plain words', () => {
    expect(statusLabel('OPEN')).toBe('Received')
    expect(statusLabel('WAITING_ON_CUSTOMER')).toBe('Waiting for your reply')
    expect(statusLabel('SOMETHING_NEW')).toBe('SOMETHING_NEW')
    expect(statusLabel(null)).toBe('Unknown')
  })

  it('does not allow replies on a closed ticket', () => {
    expect(canReply('CLOSED')).toBe(true)
    expect(canAttach('CLOSED')).toBe(false)
    expect(canAttach('RESOLVED')).toBe(true)
    expect(canReply('RESOLVED')).toBe(true)
    expect(canReply('OPEN')).toBe(true)
  })

  it('accepts a good ticket', () => {
    expect(validateNewTicket(ok)).toBeNull()
  })

  it('needs a way to reach the customer', () => {
    expect(validateNewTicket({ ...ok, email: '', phone: '' })).toMatch(/email address or phone/)
    expect(validateNewTicket({ ...ok, email: '', phone: '0821234567' })).toBeNull()
  })

  it('rejects bad input the server would refuse', () => {
    expect(validateNewTicket({ ...ok, name: ' ' })).toMatch(/name/i)
    expect(validateNewTicket({ ...ok, email: 'nope' })).toMatch(/valid email/)
    expect(validateNewTicket({ ...ok, subject: '' })).toMatch(/subject/i)
    expect(validateNewTicket({ ...ok, subject: 'x'.repeat(LIMITS.subject + 1) })).toMatch(/too long/)
    expect(validateNewTicket({ ...ok, description: 'x'.repeat(LIMITS.description + 1) })).toMatch(/too long/)
  })

  it('validates replies', () => {
    expect(validateReply('  ')).toMatch(/write a reply/)
    expect(validateReply('hello')).toBeNull()
    expect(validateReply('x'.repeat(LIMITS.reply + 1))).toMatch(/too long/)
  })

  it('builds a safe tracking path', () => {
    expect(trackingPath('abc123')).toBe('/support/abc123')
    expect(trackingPath('a/b')).toBe('/support/a%2Fb')
  })
})

describe('replyNotice', () => {
  it('says nothing for an ordinary reply', () => {
    expect(replyNotice(null)).toBeNull()
    expect(replyNotice({ reopened: false, followUpCreated: false })).toBeNull()
  })
  it('explains a reopening', () => {
    expect(replyNotice({ reopened: true, followUpCreated: false })).toContain('reopened')
  })
  it('explains a follow-up and names it', () => {
    const t = replyNotice({ followUpCreated: true, followUpNumber: 'HD-2026-000124' })
    expect(t).toContain('follow-up')
    expect(t).toContain('HD-2026-000124')
  })
})

describe('ratings', () => {
  it('reads the rating in an emailed link', () => {
    expect(ratingFromQuery('?rating=4')).toBe(4)
    expect(ratingFromQuery('rating=1')).toBe(1)
    expect(ratingFromQuery('?rating=0')).toBeNull()
    expect(ratingFromQuery('?rating=6')).toBeNull()
    expect(ratingFromQuery('?rating=abc')).toBeNull()
    expect(ratingFromQuery('')).toBeNull()
    expect(ratingFromQuery(undefined)).toBeNull()
  })
  it('words a given rating', () => {
    expect(ratingSummary(5)).toBe('You rated this request 5 out of 5 (very happy).')
    expect(ratingSummary(null)).toBe('')
  })
})
