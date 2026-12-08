import { apiClient } from "../../api/client"

const PAGE = 200

/** Joins pages of a Spring `Page` until the last one. `fetchPage(n)` returns the unwrapped page object. */
export async function collectPages(fetchPage: (page: number) => Promise<any>, maxPages = 50): Promise<any[]> {
  const out: any[] = []
  for (let n = 0; n < maxPages; n++) {
    const p = await fetchPage(n)
    if (Array.isArray(p)) return p
    const rows: any[] = p?.content ?? []
    out.push(...rows)
    if (p?.last !== false || rows.length === 0) break
  }
  return out
}

/** Every client of the practice, not just the first 200. */
export function fetchAllClients(): Promise<any[]> {
  return collectPages(async n => {
    const r = await apiClient.get(`/api/v1/accountant/clients?size=${PAGE}&page=${n}`)
    return r.data?.data ?? r.data
  })
}

/** Every row of a paged list endpoint (path may already hold a query string). */
export function fetchAllPaged(path: string): Promise<any[]> {
  const sep = path.includes("?") ? "&" : "?"
  return collectPages(async n => {
    const r = await apiClient.get(`${path}${sep}size=${PAGE}&page=${n}`)
    return r.data?.data ?? r.data
  })
}
