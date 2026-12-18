// src/pages/tasks/tasks.logic.ts
//
// Pure rules for the board: no React, no network, so they can be tested directly. Where a rule
// mirrors the backend (how a move renumbers a column, what makes a task overdue), keep them in step.
import type { Column, Task } from './tasks.types'
import { categoryOf, isOverdueDate } from './tasks.constants'

// -- Filters -----------------------------------------------------------------

export interface TaskFilters { q: string; priority: string; assignee: string; overdue: boolean; tag: string }
/** tag '' means every tag. */
export const NO_FILTERS: TaskFilters = { q: '', priority: 'ALL', assignee: 'ALL', overdue: false, tag: '' }
/** The assignee filter value that means "tasks with nobody assigned". */
export const UNASSIGNED = 'NONE'

export const countActiveFilters = (f: TaskFilters) =>
  [f.q.trim() !== '', f.priority !== 'ALL', f.assignee !== 'ALL', f.overdue, f.tag !== ''].filter(Boolean).length

/** Overdue = due before today (business day) and still open. Mirrors Task.isOverdue() on the server. */
export const isTaskOverdue = (t: Pick<Task, 'dueDate' | 'status'>, now: Date = new Date()) =>
  t.status !== 'DONE' && t.status !== 'CANCELLED' && isOverdueDate(t.dueDate, null, now)

export function filterTasks(tasks: Task[], f: TaskFilters, now: Date = new Date()): Task[] {
  const q = f.q.trim().toLowerCase()
  return tasks.filter(t => {
    if (q && !(t.title.toLowerCase().includes(q)
            || t.description?.toLowerCase().includes(q)
            || t.assigneeName?.toLowerCase().includes(q)
            || (t.tags ?? []).some(g => g.toLowerCase().includes(q)))) return false
    if (f.tag && !(t.tags ?? []).some(g => g.toLowerCase() === f.tag.toLowerCase())) return false
    if (f.priority !== 'ALL' && t.priority !== f.priority) return false
    // by id, not by display name: two people can share a name
    if (f.assignee === UNASSIGNED) { if (t.assigneeId) return false }
    else if (f.assignee !== 'ALL' && t.assigneeId !== f.assignee) return false
    if (f.overdue && !isTaskOverdue(t, now)) return false
    return true
  })
}

// -- Grouping and moving ----------------------------------------------------

const bySort = (a: Task, b: Task) => a.sortOrder - b.sortOrder || a.createdAt.localeCompare(b.createdAt)

/** Tasks per column, each column ordered by position. Every column appears, even when empty. */
export function groupByColumn(tasks: Task[], columns: Column[]): Record<string, Task[]> {
  const out: Record<string, Task[]> = {}
  for (const c of columns) out[c.id] = []
  for (const t of tasks) if (out[t.columnId]) out[t.columnId].push(t)
  for (const id of Object.keys(out)) out[id].sort(bySort)
  return out
}

/**
 * Applies a move locally before the server answers (optimistic UI): the task takes the target
 * column's status and sits at `toIndex`, and the column is renumbered 0..n-1. This is the same rule
 * TasksService.moveTask applies on the server, so the refetch that follows changes nothing visible.
 */
export function applyMove(tasks: Task[], columns: Column[], taskId: string, toColumnId: string, toIndex: number,
                          now: Date = new Date()): Task[] {
  const moving = tasks.find(t => t.id === taskId)
  const target = columns.find(c => c.id === toColumnId)
  if (!moving || !target) return tasks

  const category = categoryOf(target)
  const siblings = tasks.filter(t => t.columnId === toColumnId && t.id !== taskId).sort(bySort)
  const index = Math.max(0, Math.min(toIndex, siblings.length))
  const moved: Task = {
    ...moving,
    columnId: toColumnId,
    columnName: target.name,
    status: category,
    completedAt: category === 'DONE' ? (moving.completedAt ?? now.toISOString()) : null,
  }
  const ordered = [...siblings.slice(0, index), moved, ...siblings.slice(index)]
  const position = new Map(ordered.map((t, i) => [t.id, i]))
  return tasks.map(t => (position.has(t.id) ? { ...(t.id === taskId ? moved : t), sortOrder: position.get(t.id)! } : t))
}

// -- Stats -------------------------------------------------------------------

export interface BoardStats {
  total: number; todo: number; inProgress: number; inReview: number; blocked: number
  done: number; overdue: number; unassigned: number
}

/**
 * Counts for ONE board, taken from each task's COLUMN category (the source of truth), not from the
 * task's own status field. The old page mixed tenant-wide and board-wide numbers in one strip.
 */
export function boardStats(tasks: Task[], columns: Column[], now: Date = new Date()): BoardStats {
  const category = new Map(columns.map(c => [c.id, categoryOf(c)]))
  const s: BoardStats = { total: 0, todo: 0, inProgress: 0, inReview: 0, blocked: 0, done: 0, overdue: 0, unassigned: 0 }
  for (const t of tasks) {
    if (t.status === 'CANCELLED') continue
    s.total++
    switch (category.get(t.columnId) ?? 'TODO') {
      case 'IN_PROGRESS': s.inProgress++; break
      case 'IN_REVIEW':   s.inReview++;   break
      case 'BLOCKED':     s.blocked++;    break
      case 'DONE':        s.done++;       break
      default:            s.todo++
    }
    if (category.get(t.columnId) !== 'DONE' && isTaskOverdue({ dueDate: t.dueDate, status: t.status }, now)) s.overdue++
    if (!t.assigneeId) s.unassigned++
  }
  return s
}

/**
 * Whether to show "Mark done". A manager can on any task; someone with only TASKS_CONTRIBUTE can on a task assigned to them.
 * (The server also lets the creator, which the task list does not carry; it is the server that decides.)
 */
export const canMarkDone = (canManage: boolean, canContribute: boolean, myId: string | undefined, assigneeId: string | null) =>
  canManage || (canContribute && !!myId && myId === assigneeId)

/** Whether to offer edit and delete on a time entry: a manager on any, anyone else on the entries they logged. The server decides. */
export const canChangeTimeLog = (canManage: boolean, myId: string | undefined, entryUserId: string | null) =>
  canManage || (!!myId && myId === entryUserId)

const ACTIVITY_LABELS: Record<string, string> = {
  TIME_LOGGED: 'Logged time',
  TIME_EDITED: 'Edited a time entry',
  TIME_DELETED: 'Deleted a time entry',
  TASK_CREATED: 'Created the task',
  TASK_MOVED: 'Moved the task',
  TASK_ASSIGNED: 'Assigned the task',
  TASK_UNASSIGNED: 'Removed the assignee',
  TASK_COMPLETED: 'Completed the task',
  DUE_DATE_CHANGED: 'Changed the due date',
  PRIORITY_CHANGED: 'Changed the priority',
  LINK_CHANGED: 'Changed the linked record',
  COMMENT_ADDED: 'Commented',
  NEXT_COPY_CREATED: 'Made the next copy of this repeating task',
}
/** A plain-English name for a history line's kind. An unknown kind (added by a newer server) shows as it is, in sentence case. */
export function activityLabel(kind: string): string {
  if (ACTIVITY_LABELS[kind]) return ACTIVITY_LABELS[kind]
  const t = kind.toLowerCase().replace(/_/g, ' ')
  return t.charAt(0).toUpperCase() + t.slice(1)
}

/** Why a board's access can't be saved yet, or null when it can. A members-only board needs at least one member. */
export function accessProblem(visibility: 'COMPANY' | 'MEMBERS', memberIds: string[]): string | null {
  return visibility === 'MEMBERS' && memberIds.length === 0 ? 'Choose at least one person, or the board will be visible to administrators only.' : null
}

/** Toggles a person in or out of a list of ids, keeping the order. */
export const toggleId = (ids: string[], id: string): string[] => (ids.includes(id) ? ids.filter(x => x !== id) : [...ids, id])

/** Words for the board access log. */
export function boardAuditLabel(kind: string): string {
  if (kind === 'ADMIN_OPENED') return 'Opened as an administrator'
  if (kind === 'ACCESS_CHANGED') return 'Changed who can see the board'
  const t = kind.toLowerCase().replace(/_/g, ' ')
  return t.charAt(0).toUpperCase() + t.slice(1)
}

/** Puts "@Name " on the end of a comment, on a new word. */
export function insertMention(text: string, name: string): string {
  const sep = text.length === 0 || /\s$/.test(text) ? '' : ' '
  return `${text}${sep}@${name} `
}

/** The ids of the picked people whose "@Name" is still in the text (someone who was picked and then deleted from the comment is not told). */
export function mentionIdsIn(text: string, picked: { id: string; name: string }[]): string[] {
  const ids: string[] = []
  for (const p of picked) if (text.includes(`@${p.name}`) && !ids.includes(p.id)) ids.push(p.id)
  return ids
}

// -- Tags --------------------------------------------------------------------

export const MAX_TAGS = 10
export const MAX_TAG_LENGTH = 30

/** Adds a typed tag to a list: trimmed, spaces squeezed, ignored when blank, too long, a repeat in any letter case, or the list is full. */
export function addTag(tags: string[], typed: string): string[] {
  const t = typed.trim().replace(/\s+/g, ' ')
  if (!t || t.length > MAX_TAG_LENGTH || tags.length >= MAX_TAGS) return tags
  if (tags.some(x => x.toLowerCase() === t.toLowerCase())) return tags
  return [...tags, t]
}

/** Every tag used on these tasks, once each, in alphabetical order. */
export function tagsOnTasks(tasks: Task[]): string[] {
  const seen = new Map<string, string>()
  for (const t of tasks) for (const g of t.tags ?? []) if (!seen.has(g.toLowerCase())) seen.set(g.toLowerCase(), g)
  return [...seen.values()].sort((a, b) => a.localeCompare(b))
}

// -- Checklist items with an owner ------------------------------------------

/** You may tick an item when you may change the task's progress, or the item was given to you. */
export const canTickItem = (canChangeTask: boolean, myId: string | undefined, item: Pick<{ assigneeId?: string | null }, 'assigneeId'>) =>
  canChangeTask || (!!myId && item.assigneeId === myId)

/** The change to send when an item's owner or date is edited: an empty value clears it, because null would mean "no change". */
export function itemOwnerPatch(field: 'owner' | 'due', value: string): Record<string, unknown> {
  if (field === 'owner') return value ? { assigneeId: value } : { clearAssignee: true }
  return value ? { dueDate: value } : { clearDueDate: true }
}

// -- Changing several tasks ---------------------------------------------------

export type BulkAction = 'ASSIGN' | 'PRIORITY' | 'DUE_DATE' | 'MOVE' | 'ADD_TAG'

/** What the person still has to fill in before Apply works, or null when it can be sent. */
export function bulkProblem(action: BulkAction | '', value: string, count: number): string | null {
  if (count === 0) return 'Choose at least one task'
  if (!action) return 'Choose what to change'
  if (action === 'PRIORITY' && !value) return 'Choose a priority'
  if (action === 'MOVE' && !value) return 'Choose a list'
  if (action === 'ADD_TAG' && !value.trim()) return 'Type a tag'
  return null
}

/** The request body for the chosen change. An empty owner or date means "remove it". */
export function bulkBody(ids: string[], action: BulkAction, value: string) {
  const base = { taskIds: ids, action }
  switch (action) {
    case 'ASSIGN':   return { ...base, assigneeId: value || null }
    case 'PRIORITY': return { ...base, priority: value }
    case 'DUE_DATE': return { ...base, dueDate: value || null }
    case 'MOVE':     return { ...base, columnId: value }
    default:         return { ...base, tag: value.trim() }
  }
}

/** One sentence for the result: how many changed and how many did not. */
export function bulkMessage(r: { changed: number; failed: { reason: string }[] }): string {
  const ok = `${r.changed} ${r.changed === 1 ? 'task' : 'tasks'} changed`
  if (r.failed.length === 0) return ok
  const why = [...new Set(r.failed.map(f => f.reason))].slice(0, 2).join('; ')
  return `${ok}, ${r.failed.length} not changed (${why})`
}

// -- Saved views --------------------------------------------------------------

/** The filters as saved text: only what is set, so a saved view stays small and new filters later do not disturb old ones. */
export function serialiseFilters(f: TaskFilters): string {
  const out: Record<string, unknown> = {}
  if (f.q.trim()) out.q = f.q.trim()
  if (f.priority !== 'ALL') out.priority = f.priority
  if (f.assignee !== 'ALL') out.assignee = f.assignee
  if (f.overdue) out.overdue = true
  if (f.tag) out.tag = f.tag
  return JSON.stringify(out)
}

/** Reads saved text back into filters. Anything unreadable or of the wrong type is ignored, never an error. */
export function parseFilters(text: string): TaskFilters {
  let raw: Record<string, unknown> = {}
  try { const v = JSON.parse(text); if (v && typeof v === 'object' && !Array.isArray(v)) raw = v as Record<string, unknown> } catch { /* use no filters */ }
  const str = (k: string, d: string) => (typeof raw[k] === 'string' && raw[k] ? (raw[k] as string) : d)
  return { q: str('q', ''), priority: str('priority', 'ALL'), assignee: str('assignee', 'ALL'), overdue: raw.overdue === true, tag: str('tag', '') }
}

/** True when two sets of filters mean the same thing. */
export const sameFilters = (a: TaskFilters, b: TaskFilters) => serialiseFilters(a) === serialiseFilters(b)

// -- Repeating tasks ------------------------------------------------------------

export const REPEAT_UNITS = [{ id: 'DAY', label: 'days' }, { id: 'WEEK', label: 'weeks' }, { id: 'MONTH', label: 'months' }] as const

/** "every week", "every 3 months", or '' when the task does not repeat. */
export function repeatLabel(unit?: string | null, every?: number | null): string {
  if (!unit || !every) return ''
  const u = unit.toLowerCase()
  return every === 1 ? `every ${u}` : `every ${every} ${u}s`
}

/** What is wrong with a repeat setting, or null. A repeating task needs a due date and a whole number of 1 to 99. */
export function repeatProblem(unit: string, every: string, dueDate: string | null | undefined): string | null {
  if (!unit) return null
  const n = Number(every)
  if (!Number.isInteger(n) || n < 1 || n > 99) return 'Repeat every 1 to 99'
  if (!dueDate) return 'A repeating task needs a due date'
  return null
}
