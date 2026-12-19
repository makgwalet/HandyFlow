// Wording and checks for a client's stage, segments and contact notes. The server decides; this saves a round trip.
// Stage and segment names are the company's own. The contact log is short staff-typed notes, never message bodies or identity numbers.

export const CHANNELS = [["CALL", "Phone call"], ["EMAIL", "Email"], ["WHATSAPP", "WhatsApp"], ["SMS", "SMS"], ["MEETING", "Meeting"], ["OTHER", "Other"]] as const
export const LABEL_KINDS = [["STAGE", "Client stage"], ["SEGMENT", "Segment"], ["LEAD_STAGE", "Lead stage"], ["FEE_TYPE", "Fee type"], ["BRANCH", "Branch"]] as const

export function channelLabel(code: string): string {
  return CHANNELS.find(([c]) => c === code)?.[1] ?? code
}

/** True when the text holds 13 digits in a row (spaces and dashes ignored), which is how an identity number looks. */
export function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface NoteForm { occurredOn: string; channel: string; summary: string; followUpOn: string }

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function noteProblem(f: NoteForm, today: string): string | null {
  if (!f.occurredOn) return "Enter the date of the contact"
  if (f.occurredOn > today) return "The date of the contact cannot be in the future"
  if (!CHANNELS.some(([c]) => c === f.channel)) return "Choose how you were in touch"
  if (f.summary.trim().length < 3) return "Write a short note about what was discussed"
  if (f.summary.trim().length > 1000) return "The note is too long"
  if (looksLikeIdNumber(f.summary)) return "Do not put identity numbers in a note"
  if (f.followUpOn && f.followUpOn < f.occurredOn) return "The follow-up date cannot be before the contact"
  return null
}

export function noteRequest(f: NoteForm) {
  return { occurredOn: f.occurredOn, channel: f.channel, summary: f.summary.trim(), followUpOn: f.followUpOn || null }
}

/** What the follow-up line says: nothing, done, due today, overdue, or due later. */
export function followUpNote(followUpOn: string | null, done: boolean, today: string): { text: string; tone: "neutral" | "success" | "warning" | "danger" } | null {
  if (!followUpOn) return null
  if (done) return { text: "Follow-up done", tone: "success" }
  if (followUpOn < today) return { text: `Follow-up overdue (${followUpOn})`, tone: "danger" }
  if (followUpOn === today) return { text: "Follow-up due today", tone: "warning" }
  return { text: `Follow up on ${followUpOn}`, tone: "neutral" }
}

export function openFollowUpsNote(n: number): string {
  return n === 0 ? "" : n === 1 ? "1 follow-up is still open" : `${n} follow-ups are still open`
}
