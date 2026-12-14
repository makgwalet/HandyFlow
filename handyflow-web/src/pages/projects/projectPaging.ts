// src/pages/projects/projectPaging.ts
// Reads one page of the project list as the server sends it (Spring Page inside the usual envelope).
export const PAGE_SIZE = 100

export interface PageInfo<T> { items: T[]; page: number; last: boolean; total: number }

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function readPage<T>(r: any): PageInfo<T> {
  const d = r?.data?.data ?? r?.data ?? {}
  if (Array.isArray(d)) return { items: d as T[], page: 0, last: true, total: d.length }
  const items: T[] = Array.isArray(d.content) ? d.content : []
  const page = typeof d.number === 'number' ? d.number : 0
  const total = typeof d.totalElements === 'number' ? d.totalElements : items.length
  const last = typeof d.last === 'boolean' ? d.last : items.length < PAGE_SIZE
  return { items, page, last, total }
}

/** The page to ask for next, or undefined when the last one has been read. */
export const nextPage = <T,>(p: PageInfo<T>): number | undefined => (p.last ? undefined : p.page + 1)
