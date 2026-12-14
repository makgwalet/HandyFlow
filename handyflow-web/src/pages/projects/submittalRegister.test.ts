import { describe, expect, it } from 'vitest'
import { daysOverdue, register, type RegDoc } from './submittalRegister'

const today = new Date(2026, 11, 12)
const doc = (o: Partial<RegDoc>): RegDoc => ({ id: Math.random().toString(), documentNumber: 'S-1', documentType: 'SUBMITTAL', title: 't', revision: 'A', status: 'FOR_REVIEW', createdAt: '2026-12-01T00:00:00Z', ...o })

describe('submittal register', () => {
  it('counts days overdue only while open and past due', () => {
    expect(daysOverdue({ status: 'FOR_REVIEW', dueDate: '2026-12-09' }, today)).toBe(3)
    expect(daysOverdue({ status: 'FOR_REVIEW', dueDate: '2026-12-12' }, today)).toBe(0)
    expect(daysOverdue({ status: 'APPROVED', dueDate: '2026-12-01' }, today)).toBe(0)
    expect(daysOverdue({ status: 'CURRENT', dueDate: null }, today)).toBe(0)
  })
  it('keeps the newest revision of each number and only drawings and submittals', () => {
    const rows = register([
      doc({ id: 'a', revision: 'A', createdAt: '2026-12-01T00:00:00Z' }),
      doc({ id: 'b', revision: 'B', createdAt: '2026-12-05T00:00:00Z' }),
      doc({ id: 'c', documentType: 'REPORT', documentNumber: 'R-1' }),
      doc({ id: 'd', status: 'VOIDED', documentNumber: 'S-2' }),
    ], today)
    expect(rows.map(r => r.id)).toEqual(['b'])
  })
  it('puts late documents first, then sorts by number', () => {
    const rows = register([
      doc({ id: 'x', documentNumber: 'S-10' }), doc({ id: 'y', documentNumber: 'S-2' }),
      doc({ id: 'z', documentNumber: 'S-3', dueDate: '2026-12-01' }),
    ], today)
    expect(rows.map(r => r.id)).toEqual(['z', 'y', 'x'])
  })
})
