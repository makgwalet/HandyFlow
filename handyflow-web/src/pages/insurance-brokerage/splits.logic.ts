// Sharing a policy's commission between advisers. The server checks every rule again and decides who may change a split; this is only wording, the same checks
// shown before saving, and the request. A split changes the "by adviser" income report only: nothing is paid and no invoice changes.

export interface SplitLine { adviserUserId: string; percent: number | null }
export interface SplitRow { adviserUserId: string; adviserName: string | null; percent: number }

export const MAX_ADVISERS = 5

export function emptyLine(): SplitLine { return { adviserUserId: "", percent: null } }

/** The total of the percents typed so far (a blank counts as zero). */
export function splitTotal(lines: SplitLine[]): number { return lines.reduce((n, l) => n + (l.percent ?? 0), 0) }

/** Why the lines cannot be saved yet, or null. No lines at all is fine: it removes the split. Same wording as the server. */
export function splitProblem(lines: SplitLine[]): string | null {
  if (lines.length === 0) return null
  if (lines.length < 2) return "A split needs at least two advisers. To give everything to one adviser, remove the split and set that adviser on the client."
  if (lines.length > MAX_ADVISERS) return `A split can have at most ${MAX_ADVISERS} advisers.`
  const seen = new Set<string>()
  for (const l of lines) {
    if (!l.adviserUserId) return "Choose an adviser for every line."
    if (seen.has(l.adviserUserId)) return "An adviser can appear only once."
    seen.add(l.adviserUserId)
    if (l.percent == null || !Number.isInteger(l.percent) || l.percent < 1 || l.percent > 100) return "Each share must be a whole percent from 1 to 100."
  }
  const total = splitTotal(lines)
  if (total !== 100) return `The shares must add up to 100 (they add up to ${total}).`
  return null
}

/** Whole percents for n advisers that add up to 100; the first adviser takes what is left over. */
export function evenShares(n: number): number[] {
  if (n < 1) return []
  const base = Math.floor(100 / n)
  return Array.from({ length: n }, (_, i) => (i === 0 ? base + (100 - base * n) : base))
}

/** The body for PUT. An empty list removes the split. */
export function splitRequest(lines: SplitLine[]): { shares: { adviserUserId: string; percent: number }[] } {
  return { shares: lines.map(l => ({ adviserUserId: l.adviserUserId, percent: l.percent ?? 0 })) }
}

export function linesFromRows(rows: SplitRow[]): SplitLine[] { return rows.map(r => ({ adviserUserId: r.adviserUserId, percent: r.percent })) }

/** "Thandi 60% · Sipho 40%", or a note when the policy is not split. */
export function splitSummary(rows: SplitRow[], clientAdviserName?: string | null): string {
  if (rows.length === 0) return clientAdviserName ? `Not split: credited to ${clientAdviserName}, the client's adviser` : "Not split: credited to the client's adviser"
  return rows.map(r => `${r.adviserName || "Another user"} ${r.percent}%`).join(" · ")
}

export const SPLIT_NOTE = "Only the by-adviser income report uses this. Nothing is paid and no invoice changes. The split in force today is used for every date in a report, so changing it changes past reports too. A renewal keeps the split."
