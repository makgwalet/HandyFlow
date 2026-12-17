import { describe, it, expect } from 'vitest'
import { canMarkDone } from './tasks.logic'

describe('canMarkDone', () => {
  it('a manager can on any task', () => { expect(canMarkDone(true, false, 'u1', 'u2')).toBe(true) })
  it('a contributor can on a task assigned to them', () => { expect(canMarkDone(false, true, 'u1', 'u1')).toBe(true) })
  it('a contributor cannot on someone else\'s task', () => { expect(canMarkDone(false, true, 'u1', 'u2')).toBe(false) })
  it('a contributor cannot on an unassigned task', () => { expect(canMarkDone(false, true, 'u1', null)).toBe(false) })
  it('a reader with neither permission cannot', () => { expect(canMarkDone(false, false, 'u1', 'u1')).toBe(false) })
  it('without a signed-in id nobody gets it by assignment', () => { expect(canMarkDone(false, true, undefined, null)).toBe(false) })
})
