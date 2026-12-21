import { describe, it, expect } from 'vitest'
import { TAB_GROUPS, ALL_TABS, groupOf, startTab, isClientTab } from './clientTabs'

describe('clientTabs', () => {
  it('has five groups and every tab is in exactly one of them', () => {
    expect(TAB_GROUPS.map(g => g.label)).toEqual(['Overview', 'Compliance', 'Work', 'Billing', 'Client'])
    expect(new Set(ALL_TABS).size).toBe(ALL_TABS.length)
    expect(ALL_TABS.length).toBe(20)
  })

  it('finds the group of a tab, so a link to one tab opens its group', () => {
    expect(groupOf('requirements').id).toBe('compliance')
    expect(groupOf('time').id).toBe('work')
    expect(groupOf('agreements').id).toBe('billing')
    expect(groupOf('portal').id).toBe('client')
    expect(groupOf('overview').id).toBe('overview')
  })

  it('opens on the overview unless the link names a real tab', () => {
    expect(startTab(null)).toBe('overview')
    expect(startTab('nonsense')).toBe('overview')
    expect(startTab('deadlines')).toBe('deadlines')
    expect(isClientTab('sms')).toBe(true)
    expect(isClientTab('')).toBe(false)
  })
})
