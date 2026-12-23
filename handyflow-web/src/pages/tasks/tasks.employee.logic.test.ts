import { describe, it, expect } from 'vitest'
import { planLimitMessage, employeeStatusLabel } from './tasks.employee.logic'
import type { PlanLimit } from './tasks.api'

const p = (o: Partial<PlanLimit>): PlanLimit => ({ enforcement: 'ENFORCE', userLimit: 10, used: 10, status: 'AT_LIMIT', ...o })

describe('planLimitMessage', () => {
  it('is silent with no data, no limit, switched off or comfortably under', () => {
    expect(planLimitMessage(undefined)).toBeNull()
    expect(planLimitMessage(p({ userLimit: null, status: 'NO_LIMIT' }))).toBeNull()
    expect(planLimitMessage(p({ enforcement: 'OFF' }))).toBeNull()
    expect(planLimitMessage(p({ used: 3, status: 'OK' }))).toBeNull()
  })
  it('warns gently when close', () => {
    const m = planLimitMessage(p({ used: 8, status: 'NEAR' }))
    expect(m?.tone).toBe('info')
    expect(m?.text).toContain('8 of 10')
  })
  it('says new people are blocked only when enforced', () => {
    expect(planLimitMessage(p({}))?.text).toContain('cannot be given to anyone new')
    expect(planLimitMessage(p({ enforcement: 'MONITOR' }))?.text).not.toContain('cannot')
    expect(planLimitMessage(p({}))?.tone).toBe('warn')
  })
  it('says over the limit', () => {
    expect(planLimitMessage(p({ enforcement: 'MONITOR', used: 12, status: 'OVER' }))?.text).toContain('over')
  })
})

describe('employeeStatusLabel', () => {
  it('uses plain words', () => {
    expect(employeeStatusLabel('TERMINATED')).toBe('Left the company')
    expect(employeeStatusLabel('SUSPENDED')).toBe('Suspended')
    expect(employeeStatusLabel('REMOVED')).toBe('Removed')
    expect(employeeStatusLabel('X')).toBe('X')
  })
})
