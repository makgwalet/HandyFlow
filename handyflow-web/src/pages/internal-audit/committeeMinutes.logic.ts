// Minutes of a held committee meeting: wording and the checks the server applies. The server decides.

export const MIN_BODY = 20
export const MAX_BODY = 20000

export interface Minutes { meetingId: string; meetingStatus: string; exists: boolean; body: string | null; status: "DRAFT" | "APPROVED" | null; updatedBy: string | null; updatedAt: string | null; approvedBy: string | null; approvedAt: string | null }

export const bodyProblem = (text: string): string | null => {
  const n = text.trim().length
  return n < MIN_BODY || n > MAX_BODY ? `Write the minutes in ${MIN_BODY} to ${MAX_BODY.toLocaleString("en-ZA")} characters.` : null
}

const day = (iso: string | null) => (iso ? iso.slice(0, 10) : "")

/** One line saying where the minutes stand, or null when there is nothing to say yet. */
export const statusText = (m: Minutes): string | null => {
  if (m.meetingStatus !== "HELD") return null
  if (!m.exists) return "No minutes have been written yet."
  if (m.status === "APPROVED") return `Approved by ${m.approvedBy ?? "the head of audit"} on ${day(m.approvedAt)}. Approved minutes cannot be changed.`
  return `Draft, last saved by ${m.updatedBy ?? "someone"} on ${day(m.updatedAt)}. Not yet approved.`
}

export const canEdit = (m: Minutes, isHead: boolean) => isHead && m.meetingStatus === "HELD" && m.status !== "APPROVED"
export const canApprove = (m: Minutes, isHead: boolean) => isHead && m.exists && m.status === "DRAFT"
/** Whether the block is worth showing at all. */
export const worthShowing = (m: Minutes, isHead: boolean) => m.meetingStatus === "HELD" && (m.exists || isHead)
