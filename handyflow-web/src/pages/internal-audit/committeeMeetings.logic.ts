// Committee meetings screen: wording and input checks. The server decides.

export interface MeetingRow { id: string; title: string; meetingDate: string; status: string; reports: number; decisions: number; openDecisions: number }
export interface PackReport { reportId: string; title: string; engagementName: string; version: number; issuedAt: string | null; status: string }
export interface DecisionRow { id: string; decision: string; ownerName: string | null; dueDate: string | null; status: string; overdue: boolean; doneNote: string | null; doneAt: string | null }
export interface MeetingView { id: string; title: string; meetingDate: string; agenda: string | null; status: string; pack: PackReport[]; decisions: DecisionRow[] }
export interface SectionRow { position: number; title: string; body: string }
export interface PackReportView { report: PackReport; sections: SectionRow[] }

const STATUS_LABEL: Record<string, string> = { PLANNED: "Planned", HELD: "Held", CANCELLED: "Cancelled" }
export const meetingStatusLabel = (s: string) => STATUS_LABEL[s] ?? s
export const MIN_TEXT = 10

export const canChangeMeeting = (m: { status: string }) => m.status === "PLANNED"
export const canDecide = (m: { status: string }) => m.status === "HELD"

export const meetingProblem = (title: string, date: string): string | null =>
  !title.trim() ? "Give a title." : title.trim().length > 200 ? "The title can be up to 200 characters." : !date ? "Give the meeting date." : null
export const decisionProblem = (text: string): string | null => {
  const n = text.trim().length
  return n < MIN_TEXT || n > 1000 ? `Describe the decision in ${MIN_TEXT} to 1000 characters.` : null
}
export const doneProblem = (note: string): string | null => {
  const n = note.trim().length
  return n < MIN_TEXT || n > 500 ? `Say how it was done in ${MIN_TEXT} to 500 characters.` : null
}

/** Meetings still to come first (soonest first), then past ones (latest first). */
export function orderMeetings(rows: MeetingRow[], today: string): MeetingRow[] {
  const upcoming = rows.filter(r => r.status === "PLANNED" && r.meetingDate >= today).sort((a, b) => a.meetingDate.localeCompare(b.meetingDate))
  const rest = rows.filter(r => !upcoming.includes(r)).sort((a, b) => b.meetingDate.localeCompare(a.meetingDate))
  return [...upcoming, ...rest]
}

export const openDecisionsText = (m: MeetingRow) => (m.decisions === 0 ? "" : m.openDecisions === 0 ? "all decisions done" : `${m.openDecisions} decision${m.openDecisions === 1 ? "" : "s"} open`)
export const reportLabel = (r: { title: string; engagementName: string; version: number }) => `${r.title} (${r.engagementName}, version ${r.version})`
