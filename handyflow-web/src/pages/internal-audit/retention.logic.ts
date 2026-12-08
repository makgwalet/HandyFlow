// The Retention panel: wording for each state, and the checks the server applies. The server decides.

export interface HoldRow { id: string; engagementId: string | null; engagementName: string; reason: string; placedAt: string; releasedAt: string | null; releaseReason: string | null }
export interface RetentionRow { engagementId: string; name: string; status: string; endDate: string | null; issuedOn: string | null; retainUntil: string | null; state: string; holdReason: string | null }
export interface RetentionRegister { years: number; engagements: RetentionRow[]; holds: HoldRow[]; notice: string }

export const MIN_YEARS = 1, MAX_YEARS = 30, MIN_TEXT = 10, MAX_TEXT = 500

const STATE_LABELS: Record<string, string> = {
  HELD: "Legal hold", WITHIN_RETENTION: "Within retention", PAST_RETENTION: "Past retention", NOT_CLOSED: "Not closed", NO_DATE: "No end date",
}
export const stateLabel = (s: string) => STATE_LABELS[s] ?? s

export const yearsProblem = (y: number) => !Number.isInteger(y) || y < MIN_YEARS || y > MAX_YEARS ? `Keep records for ${MIN_YEARS} to ${MAX_YEARS} years.` : null
export const reasonProblem = (r: string) => { const n = r.trim().length; return n < MIN_TEXT || n > MAX_TEXT ? `Give a reason of ${MIN_TEXT} to ${MAX_TEXT} characters.` : null }

export const activeHolds = (r: RetentionRegister) => r.holds.filter(h => !h.releasedAt)
/** Engagements a person may consider for disposal, oldest retention date first. Nothing is deleted automatically. */
export const pastRetention = (r: RetentionRegister) => r.engagements.filter(e => e.state === "PAST_RETENTION").sort((a, b) => (a.retainUntil ?? "").localeCompare(b.retainUntil ?? ""))
