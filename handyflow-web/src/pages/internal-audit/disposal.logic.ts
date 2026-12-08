// Disposal decisions: a recorded request and approval to dispose of records past retention. The software deletes nothing; the server decides.

import { type RetentionRow, reasonProblem } from "./retention.logic"

export interface DisposalDecision { id: string; engagementId: string; engagementName: string; status: string; reason: string; requestedBy: string; requestedAt: string; decidedBy: string | null; decidedAt: string | null; decisionNote: string | null; heldNow: boolean }

const LABELS: Record<string, string> = { REQUESTED: "Waiting for a decision", APPROVED: "Approved", REJECTED: "Rejected", WITHDRAWN: "Withdrawn" }
export const statusLabel = (s: string) => LABELS[s] ?? s

export const openRequests = (d: DisposalDecision[] | undefined) => (d ?? []).filter(x => x.status === "REQUESTED")

/** Engagements past retention that have neither an open request nor an approval. */
export const requestable = (rows: RetentionRow[], d: DisposalDecision[] | undefined): RetentionRow[] => {
  const taken = new Set((d ?? []).filter(x => x.status === "REQUESTED" || x.status === "APPROVED").map(x => x.engagementId))
  return rows.filter(r => r.state === "PAST_RETENTION" && !taken.has(r.engagementId)).sort((a, b) => (a.retainUntil ?? "").localeCompare(b.retainUntil ?? ""))
}

export const requestProblem = reasonProblem

/** One line per decision for the list. */
export const decisionText = (x: DisposalDecision) => {
  const who = x.decidedBy ? ` by ${x.decidedBy}` : ""
  const held = x.status === "APPROVED" && x.heldNow ? " (a legal hold now applies)" : ""
  return `${x.engagementName}: ${statusLabel(x.status)}${x.status === "REQUESTED" ? "" : who}${held}`
}
