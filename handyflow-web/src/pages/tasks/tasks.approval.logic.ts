// src/pages/tasks/tasks.approval.logic.ts
//
// Plain rules for the department and approver screens (patch 0970 endpoints), kept apart so they can be tested without React.
import type { TaskAssignment } from './tasks.api'

/** People who can be named approver: everyone except the person the task is assigned to. */
export function approverChoices<U extends { id: string }>(users: U[], assigneeId: string | null | undefined): U[] {
  return users.filter(u => u.id !== assigneeId)
}

/** What the approval box says to this person. Null when there is no approver (nothing to say). */
export function approvalNote(a: TaskAssignment, myId: string | undefined, isAdmin: boolean, finished: boolean): string | null {
  if (!a.approverId) return null
  const who = a.approverName ?? 'the approver'
  if (finished) return `Signed off by ${who}.`
  const mine = !!myId && myId === a.approverId
  if (mine) return a.approvalRequestedAt ? 'Waiting for your sign-off. Mark it done to approve it.' : 'You are the approver. Mark it done when you have checked it.'
  const tail = isAdmin ? ' As a Tasks administrator you can also finish it.' : ''
  if (a.approvalRequestedAt) return `Waiting for ${who} to sign off.${tail}`
  return `Only ${who} can mark this done. Ask for approval when it is ready.${tail}`
}

/** The ask-for-approval button: there is an approver, the task is open, and it has not been asked for already. */
export function canAskForApproval(a: TaskAssignment, finished: boolean, mayWork: boolean): boolean {
  return mayWork && !finished && !!a.approverId && !a.approvalRequestedAt
}

export const SEND_BACK_MIN = 5
export const SEND_BACK_MAX = 2000

/** Sending back: the person is the approver (or a Tasks administrator), a sign-off request is waiting, and the task is open. */
export function canSendBack(a: TaskAssignment, myId: string | undefined, isAdmin: boolean, finished: boolean): boolean {
  if (finished || !a.approverId || !a.approvalRequestedAt) return false
  return isAdmin || myId === a.approverId
}

/** Why the comment cannot be sent yet, or null. The server checks again. */
export function sendBackProblem(comment: string): string | null {
  const c = comment.trim()
  if (c.length < SEND_BACK_MIN) return `Say what needs to change, in at least ${SEND_BACK_MIN} characters.`
  if (c.length > SEND_BACK_MAX) return `The comment can be at most ${SEND_BACK_MAX} characters.`
  return null
}
