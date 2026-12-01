// Saved views on the customer list: a name for a combination of search, filters and sort. Kept in this browser only.
import { NO_FILTERS, sortOrDefault, type ListFilters } from './filters.logic'

export interface ViewState { search: string; filters: ListFilters; sort: string }
export interface SavedView { name: string; state: ViewState }
export const MAX_VIEWS = 20
export const NAME_MAX = 40

export const viewsKey = (userId: string | null | undefined) => `crm.customers.views.v1:${userId ?? 'anon'}`

const str = (v: unknown) => (typeof v === 'string' ? v : '')
/** Reads what was stored; anything odd is dropped rather than trusted. */
export function parseViews(raw: string | null): SavedView[] {
  if (!raw) return []
  try {
    const data = JSON.parse(raw)
    if (!Array.isArray(data)) return []
    const out: SavedView[] = []
    for (const v of data) {
      const name = str(v?.name).trim()
      if (!name || name.length > NAME_MAX) continue
      const f = v?.state?.filters ?? {}
      out.push({
        name,
        state: {
          search: str(v?.state?.search),
          sort: sortOrDefault(str(v?.state?.sort)),
          filters: { ...NO_FILTERS, type: str(f.type), status: str(f.status), source: str(f.source), tag: str(f.tag), ownerId: str(f.ownerId), unowned: f.unowned === true },
        },
      })
      if (out.length >= MAX_VIEWS) break
    }
    return out
  } catch { return [] }
}

export function nameProblem(name: string): string | null {
  const n = name.trim()
  if (!n) return 'Give the view a name'
  if (n.length > NAME_MAX) return `Use at most ${NAME_MAX} characters`
  return null
}

/** Saving under a name that exists replaces that view. The list never grows past MAX_VIEWS (the oldest goes). */
export function saveView(list: SavedView[], name: string, state: ViewState): SavedView[] {
  const n = name.trim()
  const rest = list.filter(v => v.name.toLowerCase() !== n.toLowerCase())
  return [...rest, { name: n, state }].slice(-MAX_VIEWS)
}
export const removeView = (list: SavedView[], name: string): SavedView[] => list.filter(v => v.name !== name)

export function loadViews(userId: string | null | undefined): SavedView[] {
  try { return parseViews(window.localStorage.getItem(viewsKey(userId))) } catch { return [] }
}
export function storeViews(userId: string | null | undefined, list: SavedView[]): void {
  try { window.localStorage.setItem(viewsKey(userId), JSON.stringify(list)) } catch { /* private window or blocked storage: the views last for this visit only */ }
}
