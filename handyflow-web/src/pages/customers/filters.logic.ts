// The narrowing choices above the customer list. Anything left at "" means all.
export interface ListFilters { type: string; status: string; source: string; tag: string; unowned: boolean; ownerId: string }
export const NO_FILTERS: ListFilters = { type: '', status: '', source: '', tag: '', unowned: false, ownerId: '' }

export const TYPE_CHOICES = [{ id: 'LEAD', label: 'Leads' }, { id: 'CUSTOMER', label: 'Customers' }]
export const STATUS_CHOICES = [{ id: 'ACTIVE', label: 'Active' }, { id: 'INACTIVE', label: 'Inactive' }, { id: 'BLOCKED', label: 'Blocked' }]

export const isFiltered = (f: ListFilters) => !!(f.type || f.status || f.source || f.tag.trim() || f.unowned || f.ownerId)
export const filterCount = (f: ListFilters) => [f.type, f.status, f.source, f.tag.trim(), f.unowned ? '' : f.ownerId].filter(Boolean).length + (f.unowned ? 1 : 0)

/** Adds the chosen filters to the list request. */
export function applyFilters(params: URLSearchParams, f: ListFilters): void {
  if (f.type) params.set('type', f.type)
  if (f.status) params.set('status', f.status)
  if (f.source) params.set('source', f.source)
  if (f.tag.trim()) params.set('tag', f.tag.trim())
  if (f.unowned) params.set('unowned', 'true')
  else if (f.ownerId) params.set('ownerId', f.ownerId)
}

// How the list is ordered. The ids are what the server accepts (name, createdAt, updatedAt).
export const SORT_CHOICES = [
  { id: 'name,asc', label: 'Name A–Z' }, { id: 'name,desc', label: 'Name Z–A' },
  { id: 'createdAt,desc', label: 'Newest first' }, { id: 'createdAt,asc', label: 'Oldest first' },
  { id: 'updatedAt,desc', label: 'Recently changed' },
]
export const DEFAULT_SORT = 'name,asc'
export const sortOrDefault = (s: string) => (SORT_CHOICES.some(c => c.id === s) ? s : DEFAULT_SORT)

interface Person { id: string; firstName?: string; lastName?: string; email?: string }
export const personName = (u: Person) => [u.firstName, u.lastName].filter(Boolean).join(' ') || u.email || 'User'
/** id → name for the owner column; an owner who is no longer listed shows as "Former user". */
export const ownerNames = (users: Person[]): Map<string, string> => new Map(users.map(u => [u.id, personName(u)]))
export const ownerLabel = (names: Map<string, string>, ownerId: string | null | undefined): string => (ownerId ? names.get(ownerId) ?? 'Former user' : 'Nobody')

/** The request that makes the export match the list: the search text and the same filters. Empty when the list shows everyone. */
export function exportParams(search: string, f: ListFilters): URLSearchParams {
  const p = new URLSearchParams()
  if (search.trim()) p.set('search', search.trim())
  applyFilters(p, f)
  return p
}
