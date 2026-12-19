// Wording and checks for the renewals work list. The server decides what is allowed; this saves a round trip.
// Recording an outcome changes no policy and raises no invoice: renewing is still done on the policy itself.

export const OUTCOMES = [["RENEWED", "Renewed"], ["MOVED", "Moved to another insurer"], ["DECLINED", "Client declined"], ["LAPSED", "Lapsed"]] as const
export const STATE_LABEL: Record<string, string> = { OVERDUE: "Overdue", URGENT: "Due within a week", DUE_SOON: "Due within 30 days", UPCOMING: "Coming up", DONE: "Done" }
export const STATE_TONE: Record<string, "neutral" | "info" | "success" | "warning" | "danger"> = { OVERDUE: "danger", URGENT: "danger", DUE_SOON: "warning", UPCOMING: "neutral", DONE: "success" }

export function outcomeLabel(code: string | null): string {
  return OUTCOMES.find(([c]) => c === code)?.[1] ?? (code ?? "")
}

/** "in 5 days", "today", "3 days ago". */
export function daysLeftText(n: number): string {
  if (n === 0) return "today"
  const a = Math.abs(n), unit = a === 1 ? "day" : "days"
  return n > 0 ? `in ${a} ${unit}` : `${a} ${unit} ago`
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

/** The same checks the server makes. Anything other than renewed needs a reason. */
export function outcomeProblem(outcome: string, note: string): string | null {
  if (!OUTCOMES.some(([c]) => c === outcome)) return "Choose what happened at renewal"
  const n = note.trim()
  if (n.length > 500) return "The note is too long"
  if (outcome !== "RENEWED" && n.length < 3) return "Say why in a few words"
  if (looksLikeIdNumber(n)) return "Do not put identity numbers in a note"
  return null
}

export function outcomeRequest(outcome: string, note: string) {
  return { outcome, note: note.trim() || null }
}

/** The look-ahead the admin typed, or the problem with it. */
export function lookaheadProblem(text: string): string | null {
  const n = Number(text)
  if (!text.trim() || !Number.isInteger(n) || n < 14 || n > 365) return "Choose between 14 and 365 days"
  return null
}

/** The line above the list. */
export function summaryLine(rows: { state: string }[]): string {
  const open = rows.filter(r => r.state !== "DONE")
  if (rows.length === 0) return "Nothing is due for renewal in this window."
  const overdue = open.filter(r => r.state === "OVERDUE").length
  if (open.length === 0) return "Every renewal in this window has an outcome recorded."
  return `${open.length} still to deal with${overdue > 0 ? `, ${overdue} overdue` : ""}.`
}
