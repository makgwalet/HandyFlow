// src/components/ui/grid.ts — the state of a DataGrid: page, order, search and filters. It is in the address, so a view can be shared, bookmarked and reached with Back.
import { useMemo } from 'react'
import { useSearchParams } from 'react-router-dom'

export const SIZES = [25, 50, 100]

export interface GridState {
  page: number
  size: number
  /** Column key, with a minus in front for the other way round: "-date" is newest first. */
  sort: string
  search: string
  filters: Record<string, string>
}
export interface Grid extends GridState {
  /** How many filters are on, the search included. */
  active: number
  setPage: (page: number) => void
  setSize: (size: number) => void
  setSort: (sort: string) => void
  setSearch: (text: string) => void
  setFilter: (name: string, value: string) => void
  /** Search and filters off. The order stays. */
  clearAll: () => void
  /** All at once, for a saved view. */
  apply: (view: Pick<GridState, 'sort' | 'search' | 'filters'> & { size?: number }) => void
}

/** `name` keeps two grids on one page apart. `filters` are the names this grid knows; anything else in the address is left alone. */
export function useGrid({ name, sort = '', size = SIZES[0], filters = [] }: { name?: string; sort?: string; size?: number; filters?: string[] } = {}): Grid {
  const [params, setParams] = useSearchParams()
  const p = name ? `${name}.` : '', names = filters.join()
  return useMemo(() => {
    const state: GridState = {
      page: Math.max(0, (Number(params.get(`${p}page`)) || 1) - 1),
      size: SIZES.includes(Number(params.get(`${p}size`))) ? Number(params.get(`${p}size`)) : size,
      sort: params.get(`${p}sort`) ?? sort,
      search: params.get(`${p}q`) ?? '',
      filters: Object.fromEntries(filters.map(f => [f, params.get(p + f) ?? ''])),
    }
    const change = (to: Record<string, string>, step = false) => setParams(old => {
      const next = new URLSearchParams(old)
      for (const [k, v] of Object.entries(to)) if (v) next.set(p + k, v); else next.delete(p + k)
      return next
    }, { replace: !step })   // typing does not fill the history; a page or an order can be undone with Back
    return {
      ...state,
      active: Object.values(state.filters).filter(Boolean).length + (state.search ? 1 : 0),
      setPage: n => change({ page: n > 0 ? String(n + 1) : '' }, true),
      setSize: n => change({ size: n === size ? '' : String(n), page: '' }),
      setSort: s => change({ sort: s === sort ? '' : s, page: '' }, true),
      setSearch: q => change({ q, page: '' }),
      setFilter: (f, v) => change({ [f]: v, page: '' }),
      clearAll: () => change({ q: '', page: '', ...Object.fromEntries(filters.map(f => [f, ''])) }),
      apply: v => change({ q: v.search, sort: v.sort === sort ? '' : v.sort, page: '', size: !v.size || v.size === size ? '' : String(v.size), ...Object.fromEntries(filters.map(f => [f, v.filters[f] ?? ''])) }, true),
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the names of the filters are written out where the grid is used
  }, [params, setParams, p, sort, size, names])
}

export type Cell = string | number | null | undefined

/** For a list the server gives whole: search, order and page here. `text` is what is searched, `by` gives what a column is ordered by. */
export function localPage<T>(all: T[], grid: GridState, { text, by, keep }: { text: (row: T) => string; by: Record<string, (row: T) => Cell>; keep?: (row: T, filters: Record<string, string>) => boolean }): { rows: T[]; total: number; matching: T[] } {
  const words = grid.search.trim().toLowerCase().split(/\s+/).filter(Boolean)
  let matching = all.filter(r => (words.length === 0 || words.every(w => text(r).toLowerCase().includes(w))) && (!keep || keep(r, grid.filters)))
  const down = grid.sort.startsWith('-'), value = by[down ? grid.sort.slice(1) : grid.sort]
  if (value) {
    const compare = (a: Cell, b: Cell) => typeof a === 'number' && typeof b === 'number' ? a - b : String(a).localeCompare(String(b), 'en-ZA', { numeric: true, sensitivity: 'base' })
    matching = [...matching].sort((x, y) => {
      const a = value(x), b = value(y), noA = a === null || a === undefined || a === '', noB = b === null || b === undefined || b === ''
      return noA || noB ? Number(noA) - Number(noB) : down ? compare(b, a) : compare(a, b)   // nothing goes last, either way round
    })
  }
  return { rows: matching.slice(grid.page * grid.size, (grid.page + 1) * grid.size), total: matching.length, matching }
}

/** A table for a spreadsheet. A cell that a spreadsheet would run as a formula gets an apostrophe in front. */
export function toCsv(head: string[], rows: Cell[][]): string {
  const cell = (v: Cell) => {
    if (typeof v === 'number') return String(v)
    const t = v ?? '', safe = /^[=+\-@\t\r]/.test(t) ? `'${t}` : t
    return /[",\n\r;]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe
  }
  return '\uFEFF' + [head, ...rows].map(r => r.map(cell).join(',')).join('\r\n')
}

export function download(fileName: string, content: BlobPart, type = 'text/csv;charset=utf-8') {
  const url = URL.createObjectURL(new Blob([content], { type })), a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 10_000)
}
