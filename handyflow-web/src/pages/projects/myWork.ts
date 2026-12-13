// Presentation helpers for the "My work" screen. The server already sorts the list; this only groups it for display.
export type Kind = 'TASK' | 'SNAG' | 'RFI' | 'ISSUE' | 'ACTION'
export type Bucket = 'OVERDUE' | 'TODAY' | 'SOON' | 'LATER' | 'NO_DATE'

export interface WorkItem {
  kind: Kind; id: string; projectId: string; projectName: string | null; ref: string | null
  title: string; status: string; dueDate: string | null; bucket: Bucket
}

export const BUCKET_ORDER: Bucket[] = ['OVERDUE', 'TODAY', 'SOON', 'LATER', 'NO_DATE']
export const BUCKET_LABEL: Record<Bucket, string> = {
  OVERDUE: 'Overdue', TODAY: 'Due today', SOON: 'Next 7 days', LATER: 'Later', NO_DATE: 'No date',
}
export const KIND_LABEL: Record<Kind, string> = { TASK: 'Task', SNAG: 'Snag', RFI: 'RFI', ISSUE: 'Issue', ACTION: 'Action' }

/** Items per bucket in display order; empty buckets are left out. Keeps the server's order inside a bucket. */
export function groupByBucket(items: WorkItem[]): { bucket: Bucket; label: string; items: WorkItem[] }[] {
  return BUCKET_ORDER
    .map(b => ({ bucket: b, label: BUCKET_LABEL[b], items: items.filter(i => i.bucket === b) }))
    .filter(g => g.items.length > 0)
}

/** "3 days overdue", "due today", "due in 2 days", or "" when there is no date. */
export function dueText(dueDate: string | null, today: string): string {
  if (!dueDate) return ''
  const d = Math.round((Date.parse(dueDate + 'T00:00:00Z') - Date.parse(today + 'T00:00:00Z')) / 86_400_000)
  if (d === 0) return 'due today'
  if (d < 0) return `${-d} day${d === -1 ? '' : 's'} overdue`
  return `due in ${d} day${d === 1 ? '' : 's'}`
}

/** Whole days a change order has been waiting for approval, and how to say it. */
export function waitingText(submittedAt: string | null, now: Date = new Date()): string {
  if (!submittedAt) return ''
  const days = Math.max(0, Math.floor((now.getTime() - new Date(submittedAt).getTime()) / 86_400_000))
  return days === 0 ? 'Submitted today' : days === 1 ? 'Waiting 1 day' : `Waiting ${days} days`
}
