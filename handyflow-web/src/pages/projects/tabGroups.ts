// The project's 16 tabs, gathered into 6 groups so the bar fits one line: pick a group, then a tab inside it.
export type TabKey = 'overview'|'gantt'|'tasks'|'resources'|'budget'|'changes'|'claims'|'subcontracts'|'time'|'risks'|'documents'|'transmittals'|'field'|'safety'|'rfi'|'portal'|'lifecycle'

export interface TabGroup { key: string; label: string; tabs: { key: TabKey; label: string }[] }

export const TAB_GROUPS: TabGroup[] = [
  { key: 'overview', label: 'Overview', tabs: [{ key: 'overview', label: 'Overview' }] },
  { key: 'plan',     label: 'Plan',     tabs: [{ key: 'gantt', label: 'Schedule' }, { key: 'tasks', label: 'Tasks' }, { key: 'resources', label: 'Resources' }] },
  { key: 'money',    label: 'Money',    tabs: [{ key: 'budget', label: 'Budget & cost' }, { key: 'changes', label: 'Change orders' }, { key: 'claims', label: 'Claims' }, { key: 'subcontracts', label: 'Subcontracts' }, { key: 'time', label: 'Time' }] },
  { key: 'site',     label: 'Site',     tabs: [{ key: 'field', label: 'Field' }, { key: 'safety', label: 'Safety' }, { key: 'risks', label: 'Risks' }, { key: 'rfi', label: 'RFI' }] },
  { key: 'documents', label: 'Documents', tabs: [{ key: 'documents', label: 'Documents' }, { key: 'transmittals', label: 'Transmittals' }] },
  { key: 'client',   label: 'Client & status', tabs: [{ key: 'portal', label: 'Client portal' }, { key: 'lifecycle', label: 'Lifecycle' }] },
]

export function groupOf(tab: TabKey): TabGroup {
  return TAB_GROUPS.find(g => g.tabs.some(t => t.key === tab)) ?? TAB_GROUPS[0]
}

/** The tab a group opens on; keeps the current tab if it already belongs to that group. */
export function tabFor(group: TabGroup, current: TabKey): TabKey {
  return group.tabs.some(t => t.key === current) ? current : group.tabs[0].key
}
