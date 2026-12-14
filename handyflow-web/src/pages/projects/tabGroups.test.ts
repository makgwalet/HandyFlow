import { describe, it, expect } from 'vitest'
import { TAB_GROUPS, groupOf, tabFor, type TabKey } from './tabGroups'

const ALL: TabKey[] = ['overview','gantt','tasks','resources','budget','changes','claims','subcontracts','time','risks','documents','transmittals','field','safety','rfi','portal','lifecycle']

describe('tab groups', () => {
  it('holds every tab exactly once', () => {
    const keys = TAB_GROUPS.flatMap(g => g.tabs.map(t => t.key))
    expect([...keys].sort()).toEqual([...ALL].sort())
  })
  it('finds the group of a tab', () => {
    expect(groupOf('changes').key).toBe('money')
    expect(groupOf('rfi').key).toBe('site')
    expect(groupOf('lifecycle').key).toBe('client')
  })
  it('opens a group on its first tab, or keeps the current one inside it', () => {
    const plan = TAB_GROUPS.find(g => g.key === 'plan')!
    expect(tabFor(plan, 'budget')).toBe('gantt')
    expect(tabFor(plan, 'tasks')).toBe('tasks')
  })
})
