import { describe, expect, it } from 'vitest'
import { cellTitle, LEVEL_STYLE, weekLabel } from './capacity'

describe('capacity helpers', () => {
  it('describes a booked cell with each project share', () => {
    expect(cellTitle(120, [{ projectLabel: 'P1 Mall', pct: 60 }, { projectLabel: 'P2 Road', pct: 60 }])).toBe('120% booked: P1 Mall 60%, P2 Road 60%')
  })
  it('says not booked for an empty cell', () => { expect(cellTitle(0, [])).toBe('Not booked') })
  it('has a style for every level', () => { expect(Object.keys(LEVEL_STYLE)).toEqual(['NONE', 'LOW', 'OK', 'FULL', 'OVER']) })
  it('labels a week by its day and month', () => { expect(weekLabel('2026-12-14')).toMatch(/14/) })
})
