// Wording and checks for the complaints register. The server decides; this saves a round trip.
// The register sets no response-time targets and claims no standard is met: it shows what was received, who handles it and how many days it has been open.

export const STATUSES = [["RECEIVED", "Received"], ["INVESTIGATING", "Investigating"], ["RESOLVED", "Resolved"], ["CLOSED", "Closed"]] as const
export const STATUS_TONE: Record<string, "neutral" | "info" | "warning" | "success"> = { RECEIVED: "neutral", INVESTIGATING: "warning", RESOLVED: "info", CLOSED: "success" }

export function statusLabel(code: string): string {
  return STATUSES.find(([c]) => c === code)?.[1] ?? code
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface ComplaintForm { clientId: string; receivedOn: string; subject: string; details: string }

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function complaintProblem(f: ComplaintForm, today: string, needClient: boolean): string | null {
  if (needClient && !f.clientId) return "Choose the client"
  if (!f.receivedOn) return "Enter the date the complaint was received"
  if (f.receivedOn > today) return "The date received cannot be in the future"
  const s = f.subject.trim()
  if (s.length < 3) return "Say what the complaint is about in a few words"
  if (s.length > 200) return "The subject is too long"
  if (f.details.length > 1000) return "The details are too long"
  if (looksLikeIdNumber(s) || looksLikeIdNumber(f.details)) return "Do not put identity numbers in a complaint"
  return null
}

export function complaintRequest(f: ComplaintForm) {
  return { clientId: f.clientId, receivedOn: f.receivedOn, subject: f.subject.trim(), details: f.details.trim() || null }
}

/** What staff can do next with a complaint. Nothing once closed. */
export function nextMove(status: string): { to: string; label: string; needsNote: boolean } | null {
  if (status === "RECEIVED") return { to: "INVESTIGATING", label: "Start investigating", needsNote: false }
  if (status === "INVESTIGATING") return { to: "RESOLVED", label: "Resolve", needsNote: true }
  if (status === "RESOLVED") return { to: "CLOSED", label: "Close", needsNote: false }
  return null
}

export function noteProblem(note: string): string | null {
  const t = note.trim()
  if (t.length < 3) return "Say how it was resolved in a few words"
  if (t.length > 500) return "The note is too long"
  if (looksLikeIdNumber(t)) return "Do not put identity numbers in a note"
  return null
}

/** "Open for 5 days" while open, "Took 7 days" once closed. */
export function daysOpenText(days: number, status: string): string {
  const unit = days === 1 ? "day" : "days"
  return status === "CLOSED" ? `Took ${days} ${unit}` : `Open for ${days} ${unit}`
}

export function registerLine(rows: { status: string }[]): string {
  if (rows.length === 0) return "No complaints to show."
  const open = rows.filter(r => r.status !== "CLOSED").length
  return open === 0 ? "Every complaint here is closed." : `${open} complaint${open === 1 ? " is" : "s are"} still open.`
}
