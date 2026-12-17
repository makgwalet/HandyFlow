import { describe, expect, it } from 'vitest'
import { idleExpired, lockMinutesProblem, sameUser, UnlockGuard } from './lock'

describe('lock rules', () => {
  it('locks only after the idle time, and never when set to 0', () => {
    expect(idleExpired(0, 9 * 60_000, 10)).toBe(false)
    expect(idleExpired(0, 10 * 60_000, 10)).toBe(true)
    expect(idleExpired(0, 9_999_999_999, 0)).toBe(false)
  })
  it('accepts whole minutes from 0 to 240 only', () => {
    expect(lockMinutesProblem(0)).toBeNull()
    expect(lockMinutesProblem(240)).toBeNull()
    expect(lockMinutesProblem(241)).toMatch(/at most 240/)
    expect(lockMinutesProblem(1.5)).toMatch(/whole minutes/)
    expect(lockMinutesProblem(-1)).toMatch(/whole minutes/)
    expect(lockMinutesProblem(NaN)).toMatch(/whole minutes/)
  })
  it('holds the till for 30 seconds after five wrong passwords, and a right one clears the count', () => {
    const g = new UnlockGuard()
    for (let i = 0; i < 4; i++) g.failed(1000)
    expect(g.waitSeconds(1000)).toBe(0)
    g.failed(1000)
    expect(g.waitSeconds(1000)).toBe(30)
    expect(g.waitSeconds(1000 + 31_000)).toBe(0)
    g.failed(50_000); g.succeeded()
    for (let i = 0; i < 4; i++) g.failed(60_000)
    expect(g.waitSeconds(60_000)).toBe(0)
  })
  it('lets only the account that locked the till unlock it', () => {
    expect(sameUser('u1', 'u1')).toBe(true)
    expect(sameUser('u1', 'u2')).toBe(false)
    expect(sameUser('', '')).toBe(false)
  })
})
