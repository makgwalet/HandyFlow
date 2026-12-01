// The customer's own page: /customers/customers/:id and /customers/customers/:id/:tab. Pure helpers.

export const RECORD_TABS = [
  { key: 'overview', label: 'Overview' },
  { key: 'contacts', label: 'Contacts' },
  { key: 'opportunities', label: 'Opportunities' },
  { key: 'group', label: 'Group' },
  { key: 'followups', label: 'Follow-ups' },
  { key: 'communications', label: 'Communications' },
  { key: 'consent', label: 'Consent' },
] as const

export type RecordTab = (typeof RECORD_TABS)[number]['key']

const ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/** The tab named in the address, or Overview when it is missing or unknown. */
export function tabFrom(raw: string | undefined): RecordTab {
  return RECORD_TABS.find(t => t.key === raw)?.key ?? 'overview'
}

export const isCustomerId = (raw: string | undefined): raw is string => !!raw && ID.test(raw)

/** The address of a customer's page; Overview has the short address. */
export function recordPath(id: string, tab: RecordTab = 'overview'): string {
  return tab === 'overview' ? `/customers/customers/${id}` : `/customers/customers/${id}/${tab}`
}

export const LIST_PATH = '/customers/customers'
