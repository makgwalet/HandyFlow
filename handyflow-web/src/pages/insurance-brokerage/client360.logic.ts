// Wording and search for the one-page client summary. It only reads what is already recorded and works out nothing new: counts are counts of the
// rows shown, and no total, balance or score is calculated.
export const CLOSED_CLAIM = ["SETTLED", "REJECTED", "CLOSED"] as const
export const CLOSED_COMPLAINT = ["RESOLVED", "CLOSED"] as const
export const CLOSED_QUOTE = ["ACCEPTED", "DECLINED", "EXPIRED"] as const
export const SEARCH_MIN = 2
export const SEARCH_LIMIT = 20

export interface Findable { id: string; clientName: string; contactName: string | null; active: boolean }

/** Clients whose name or contact name contains the typed words (all of them, any order). Active clients first, then by name; at most 20. */
export function findClients<T extends Findable>(clients: T[], query: string): T[] {
  const words = query.trim().toLowerCase().split(/\s+/).filter(Boolean)
  if (query.trim().length < SEARCH_MIN) return []
  const hits = clients.filter(c => {
    const hay = `${c.clientName} ${c.contactName ?? ""}`.toLowerCase()
    return words.every(w => hay.includes(w))
  })
  hits.sort((a, b) => (a.active === b.active ? a.clientName.localeCompare(b.clientName) : a.active ? -1 : 1))
  return hits.slice(0, SEARCH_LIMIT)
}

export function searchHint(query: string, found: number): string {
  if (query.trim().length < SEARCH_MIN) return `Type at least ${SEARCH_MIN} letters of a client or contact name.`
  if (found === 0) return "No client you can see matches that."
  return found === SEARCH_LIMIT ? `Showing the first ${SEARCH_LIMIT}. Type more to narrow it down.` : `${found} client${found === 1 ? "" : "s"} found.`
}

export interface Overview {
  policies: { status: string }[]
  quoteRequests: { status: string }[]
  claims: { status: string }[]
  complaints: { status: string }[]
  fees: { status: string }[]
}

const notIn = (rows: { status: string }[], closed: readonly string[]) => rows.filter(r => !closed.includes(r.status)).length

/** Counts of what is still open among the rows shown (the latest ten of each). */
export function openCounts(o: Overview) {
  return {
    quotes: notIn(o.quoteRequests, CLOSED_QUOTE),
    claims: notIn(o.claims, CLOSED_CLAIM),
    complaints: notIn(o.complaints, CLOSED_COMPLAINT),
    fees: o.fees.filter(f => f.status === "CHARGED").length,
  }
}

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`

/** One plain line about what is open. Says "latest" because only the latest ten of each kind are shown. */
export function overviewLine(o: Overview): string {
  const c = openCounts(o)
  const parts = [
    c.quotes > 0 ? plural(c.quotes, "quote request", "quote requests") : "",
    c.claims > 0 ? plural(c.claims, "open claim", "open claims") : "",
    c.complaints > 0 ? plural(c.complaints, "open complaint", "open complaints") : "",
    c.fees > 0 ? plural(c.fees, "unpaid fee", "unpaid fees") : "",
  ].filter(Boolean)
  return parts.length === 0 ? "Nothing open among the latest records." : `Open among the latest records: ${parts.join(", ")}.`
}

/** Shown under a list that is cut at the latest ten, so nobody takes it for the full history. */
export function cutNote(shown: number, limit: number, what: string): string {
  return shown >= limit ? `Showing the latest ${limit} ${what}. Older ones are on their own screens.` : ""
}
