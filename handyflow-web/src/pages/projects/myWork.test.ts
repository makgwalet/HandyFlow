import { describe, it, expect } from 'vitest'
import { groupByBucket, dueText, type WorkItem } from './myWork'

const it1 = (ref: string, bucket: WorkItem['bucket']): WorkItem =>
  ({ kind: 'TASK', id: ref, projectId: 'p', projectName: 'Mall', ref, title: 't', status: 'OPEN', dueDate: null, bucket })

describe('my work grouping', () => {
  it('groups in urgency order, drops empty groups and keeps the server order inside a group', () => {
    const g = groupByBucket([it1('c', 'LATER'), it1('a', 'OVERDUE'), it1('b', 'OVERDUE'), it1('d', 'NO_DATE')])
    expect(g.map(x => x.bucket)).toEqual(['OVERDUE', 'LATER', 'NO_DATE'])
    expect(g[0].items.map(x => x.ref)).toEqual(['a', 'b'])
  })
  it('words the due date', () => {
    expect(dueText(null, '2026-12-11')).toBe('')
    expect(dueText('2026-12-11', '2026-12-11')).toBe('due today')
    expect(dueText('2026-12-10', '2026-12-11')).toBe('1 day overdue')
    expect(dueText('2026-12-08', '2026-12-11')).toBe('3 days overdue')
    expect(dueText('2026-12-12', '2026-12-11')).toBe('due in 1 day')
    expect(dueText('2026-12-20', '2026-12-11')).toBe('due in 9 days')
  })
})

import { waitingText } from './myWork'
describe('waitingText', () => {
  const now = new Date('2026-12-12T10:00:00Z')
  it('says how long a change order has waited', () => {
    expect(waitingText('2026-12-12T08:00:00Z', now)).toBe('Submitted today')
    expect(waitingText('2026-12-11T08:00:00Z', now)).toBe('Waiting 1 day')
    expect(waitingText('2026-12-05T08:00:00Z', now)).toBe('Waiting 7 days')
    expect(waitingText(null, now)).toBe('')
  })
})
