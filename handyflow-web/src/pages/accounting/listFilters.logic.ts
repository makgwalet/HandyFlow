/** Searching and paging the journal and bank-line lists (audit finding 1.9). The server checks everything again. */

export const PAGE_SIZE = 25

/** `?a=1&b=x` from the parameters that have a value; empty ones are left out. */
export function buildQuery(params: Record<string, string | number | null | undefined>): string {
  const parts: string[] = []
  for (const [k, v] of Object.entries(params)) {
    if (v === null || v === undefined) continue
    const s = String(v).trim()
    if (s === "") continue
    parts.push(`${encodeURIComponent(k)}=${encodeURIComponent(s)}`)
  }
  return parts.length ? `?${parts.join("&")}` : ""
}

/** "26–50 of 130", or "No results". {@code page} counts from 0. */
export function pageSummary(page: number, size: number, total: number): string {
  if (total <= 0) return "No results"
  const first = page * size + 1
  const last = Math.min((page + 1) * size, total)
  return `${first}–${last} of ${total}`
}

/** The index of the last page (0 when there is nothing). */
export function lastPage(size: number, total: number): number {
  return total <= 0 ? 0 : Math.ceil(total / size) - 1
}

/** What is wrong with the date range, or null. */
export function rangeProblem(from: string, to: string): string | null {
  return from && to && from > to ? "The 'from' date is after the 'to' date" : null
}

export function anyFilter(values: Array<string | null | undefined>): boolean {
  return values.some(v => v !== null && v !== undefined && v.trim() !== "" && v !== "ALL")
}
