// src/pages/projects/submittalRegister.ts
// The register of drawings and submittals: one row per document number (its latest revision), with who it is waiting on and how late it is.
export interface RegDoc {
  id: string; documentNumber: string | null; documentType: string; title: string; revision: string | null; status: string
  createdAt: string; specSection?: string | null; dueDate?: string | null; ballInCourt?: string | null
}

export const BALL_LABEL: Record<string, string> = { CONTRACTOR: 'Contractor', DESIGNER: 'Designer', CLIENT: 'Client', INTERNAL: 'Internal' }
const CLOSED = new Set(['APPROVED', 'REJECTED', 'SUPERSEDED', 'VOIDED'])

export const isOpen = (status: string) => !CLOSED.has(status)

/** Days past the needed-by date while the document is still open; 0 when not late. */
export function daysOverdue(d: Pick<RegDoc, 'status' | 'dueDate'>, today: Date = new Date()): number {
  if (!d.dueDate || !isOpen(d.status)) return 0
  const due = new Date(`${d.dueDate}T00:00:00`)
  const t = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  const diff = Math.round((t.getTime() - due.getTime()) / 86_400_000)
  return diff > 0 ? diff : 0
}

/** Drawings and submittals only, newest revision of each document number; voided rows are left out. Late ones first, then by number. */
export function register(docs: RegDoc[], today: Date = new Date()): RegDoc[] {
  const latest = new Map<string, RegDoc>()
  for (const d of docs) {
    if ((d.documentType !== 'DRAWING' && d.documentType !== 'SUBMITTAL') || d.status === 'VOIDED') continue
    const key = `${d.documentType}|${d.documentNumber?.trim() || d.id}`
    const cur = latest.get(key)
    if (!cur || d.createdAt > cur.createdAt) latest.set(key, d)
  }
  return [...latest.values()].sort((a, b) =>
    daysOverdue(b, today) - daysOverdue(a, today) || (a.documentNumber ?? '').localeCompare(b.documentNumber ?? '', undefined, { numeric: true }))
}
