import { describe, it, expect } from 'vitest'
import { statusLabel, canReply, validateNewTicket, validateReply, trackingPath, LIMITS } from './portal.logic'

const ok = { name: 'Ann', email: 'ann@example.com', phone: '', subject: 'Printer', description: 'It is broken' }

describe('desk portal logic', () => {
  it('labels statuses in plain words', () => {
    expect(statusLabel('OPEN')).toBe('Received')
    expect(statusLabel('WAITING_ON_CUSTOMER')).toBe('Waiting for your reply')
    expect(statusLabel('SOMETHING_NEW')).toBe('SOMETHING_NEW')
    expect(statusLabel(null)).toBe('Unknown')
  })

  it('does not allow replies on a closed ticket', () => {
    expect(canReply('CLOSED')).toBe(false)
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
