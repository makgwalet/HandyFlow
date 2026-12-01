import { lostProblem, type LostReason } from './pipeline.logic'
// Picking several customers on the list and changing them together.
export type ServerAction = 'ADD_TAG' | 'REMOVE_TAG' | 'ASSIGN_OWNER' | 'SET_STATUS' | 'SET_STAGE'
export type BulkAction = ServerAction | 'ADD_TO_CAMPAIGN'
/** What the server takes in one call. */
export const BULK_MAX = 200
/** Most customers that can be picked at once; they are sent in calls of BULK_MAX. */
export const SELECT_MAX = 2000
export const BULK_ACTIONS: { id: BulkAction; label: string }[] = [
  { id: 'ADD_TAG', label: 'Add a tag' }, { id: 'REMOVE_TAG', label: 'Remove a tag' }, { id: 'ASSIGN_OWNER', label: 'Set the owner' },
  { id: 'SET_STATUS', label: 'Set the status' }, { id: 'SET_STAGE', label: 'Move leads to a stage' }, { id: 'ADD_TO_CAMPAIGN', label: 'Add to a campaign' },
]

export interface CampaignChoice { id: string; name: string; status: string }
/** Campaigns people can still be added to (a finished one cannot change). */
export const campaignChoices = (all: CampaignChoice[]) => all.filter(c => c.status !== 'COMPLETED')
export const campaignLabel = (c: CampaignChoice) => c.status === 'ACTIVE' ? c.name : `${c.name} (${c.status.toLowerCase()})`
export interface BulkResult { done: number; failed: number; failures: { id: string; reason: string }[] }

export function toggleId(selected: ReadonlySet<string>, id: string): Set<string> {
  const next = new Set(selected)
  if (next.has(id)) next.delete(id); else next.add(id)
  return next
}
/** The header box: everything on the page is picked → clear them; otherwise pick the whole page. */
export function togglePage(selected: ReadonlySet<string>, pageIds: string[]): Set<string> {
  const all = pageIds.length > 0 && pageIds.every(id => selected.has(id))
  const next = new Set(selected)
  for (const id of pageIds) { if (all) next.delete(id); else next.add(id) }
  return next
}
export const pageState = (selected: ReadonlySet<string>, pageIds: string[]): 'none' | 'some' | 'all' => {
  const n = pageIds.filter(id => selected.has(id)).length
  return n === 0 ? 'none' : n === pageIds.length ? 'all' : 'some'
}

/** What the choices need before the button works. */
export function bulkProblem(action: BulkAction, count: number, tag: string, ownerChosen: boolean, campaignId = '', status = '', stage = '', lostReason = '', lostNote = ''): string | null {
  if (count === 0) return 'Pick at least one customer'
  if (count > SELECT_MAX) return `Pick at most ${SELECT_MAX} at a time`
  if ((action === 'ADD_TAG' || action === 'REMOVE_TAG') && !tag.trim()) return 'Choose a tag'
  if (action === 'SET_STATUS' && !status) return 'Choose a status'
  if (action === 'SET_STAGE') {
    if (!stage) return 'Choose a stage'
    if (stage === 'LOST') return lostProblem((lostReason || '') as LostReason | '', lostNote)
  }
  if (action === 'ADD_TO_CAMPAIGN' && !campaignId) return 'Choose a campaign'
  if (action === 'ASSIGN_OWNER' && !ownerChosen) return 'Choose an owner, or "Nobody"'
  return null
}
/** ownerId '' means "Nobody": the server clears the owner. */
export function bulkBody(action: ServerAction, ids: Set<string>, tag: string, ownerId: string, status = '', stage = '', lostReason = '', lostNote = '') {
  const tagged = action === 'ADD_TAG' || action === 'REMOVE_TAG'
  return { ids: [...ids], action, tag: tagged ? tag.trim() : null, ownerId: action === 'ASSIGN_OWNER' && ownerId ? ownerId : null, status: action === 'SET_STATUS' && status ? status : null,
    stage: action === 'SET_STAGE' && stage ? stage : null,
    lostReason: action === 'SET_STAGE' && stage === 'LOST' && lostReason ? lostReason : null,
    lostNote: action === 'SET_STAGE' && stage === 'LOST' && lostNote.trim() ? lostNote.trim() : null }
}
export function resultMessage(r: BulkResult): string {
  const c = (n: number) => `${n} customer${n === 1 ? '' : 's'}`
  if (r.failed === 0) return `Changed ${c(r.done)}.`
  const first = r.failures[0]?.reason ? ` First problem: ${r.failures[0].reason}` : ''
  return `Changed ${c(r.done)}; ${r.failed} could not be changed.${first}`
}

/** Blocking stops quotes, invoices and bookings for these customers, so it is asked about once more. */
export const needsConfirm = (action: BulkAction, status: string) => action === 'SET_STATUS' && status === 'BLOCKED'
export const confirmText = (count: number) => `Block ${count} customer${count === 1 ? '' : 's'}? They will get no new quotes, invoices or bookings until unblocked.`

export const deleteConfirmText = (count: number) => `Delete ${count} customer${count === 1 ? '' : 's'}? You can bring them back from the Deleted tab.`
export function deleteMessage(r: BulkResult): string {
  const c = (n: number) => `${n} customer${n === 1 ? '' : 's'}`
  if (r.failed === 0) return `Deleted ${c(r.done)}.`
  const first = r.failures[0]?.reason ? ` First reason: ${r.failures[0].reason}` : ''
  return `Deleted ${c(r.done)}; ${r.failed} could not be deleted.${first}`
}

export function chunk<T>(items: T[], size = BULK_MAX): T[][] {
  const out: T[][] = []
  for (let i = 0; i < items.length; i += size) out.push(items.slice(i, i + size))
  return out
}
export const mergeResults = (rs: BulkResult[]): BulkResult => ({
  done: rs.reduce((n, r) => n + r.done, 0), failed: rs.reduce((n, r) => n + r.failed, 0), failures: rs.flatMap(r => r.failures),
})

/** What the page offers after the whole page is ticked: pick everything that matches. */
export interface MatchingIds { ids: string[]; total: number; truncated: boolean }
export function selectAllOffer(pageAllPicked: boolean, pickedCount: number, pageCount: number, total: number): 'offer' | 'all' | null {
  if (!pageAllPicked || total <= pageCount) return null
  return pickedCount > pageCount ? 'all' : 'offer'
}
export const offerText = (total: number) => total > SELECT_MAX ? `Select the first ${SELECT_MAX} of ${total} that match` : `Select all ${total} that match`
export const allText = (count: number, total: number) => count < total ? `The first ${count} of ${total} matching customers are selected.` : `All ${count} matching customers are selected.`
