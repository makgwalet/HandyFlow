import { describe, it, expect } from 'vitest'
import { canMarkDone } from './tasks.logic'

describe('canMarkDone', () => {
  it('a manager can on any task', () => { expect(canMarkDone(true, false, 'u1', 'u2')).toBe(true) })
  it('a contributor can on a task assigned to them', () => { expect(canMarkDone(false, true, 'u1', 'u1')).toBe(true) })
  it('a contributor cannot on someone else\'s task', () => { expect(canMarkDone(false, true, 'u1', 'u2')).toBe(false) })
  it('a contributor cannot on an unassigned task', () => { expect(canMarkDone(false, true, 'u1', null)).toBe(false) })
  it('a reader with neither permission cannot', () => { expect(canMarkDone(false, false, 'u1', 'u1')).toBe(false) })
  it('without a signed-in id nobody gets it by assignment', () => { expect(canMarkDone(false, true, undefined, null)).toBe(false) })
})

import { canChangeTimeLog, activityLabel } from './tasks.logic'

describe('canChangeTimeLog', () => {
  it('a manager can change any entry', () => { expect(canChangeTimeLog(true, 'u1', 'u2')).toBe(true) })
  it('anyone can change their own', () => { expect(canChangeTimeLog(false, 'u1', 'u1')).toBe(true) })
  it('not someone else\'s', () => { expect(canChangeTimeLog(false, 'u1', 'u2')).toBe(false) })
  it('not when the entry has no user or nobody is signed in', () => {
    expect(canChangeTimeLog(false, 'u1', null)).toBe(false)
    expect(canChangeTimeLog(false, undefined, null)).toBe(false)
  })
})

describe('activityLabel', () => {
  it('names the known kinds', () => {
    expect(activityLabel('TIME_LOGGED')).toBe('Logged time')
    expect(activityLabel('TIME_EDITED')).toBe('Edited a time entry')
    expect(activityLabel('TIME_DELETED')).toBe('Deleted a time entry')
  })
  it('names the task events', () => {
    for (const k of ['TASK_CREATED','TASK_MOVED','TASK_ASSIGNED','TASK_UNASSIGNED','TASK_COMPLETED','DUE_DATE_CHANGED','PRIORITY_CHANGED','LINK_CHANGED','COMMENT_ADDED'])
      expect(activityLabel(k)).not.toMatch(/_|^[a-z]/)
    expect(activityLabel('TASK_MOVED')).toBe('Moved the task')
  })
  it('shows an unknown kind readably', () => { expect(activityLabel('SOMETHING_NEW')).toBe('Something new') })
})

import { accessProblem, toggleId, boardAuditLabel } from './tasks.logic'

describe('board access rules', () => {
  it('a company board can be saved with nobody listed', () => { expect(accessProblem('COMPANY', [])).toBeNull() })
  it('a members-only board needs a member', () => {
    expect(accessProblem('MEMBERS', [])).toMatch(/at least one person/)
    expect(accessProblem('MEMBERS', ['u1'])).toBeNull()
  })
  it('toggleId adds and removes, keeping order', () => {
    expect(toggleId(['a', 'b'], 'c')).toEqual(['a', 'b', 'c'])
    expect(toggleId(['a', 'b', 'c'], 'b')).toEqual(['a', 'c'])
  })
  it('names the log kinds', () => {
    expect(boardAuditLabel('ADMIN_OPENED')).toBe('Opened as an administrator')
    expect(boardAuditLabel('ACCESS_CHANGED')).toBe('Changed who can see the board')
    expect(boardAuditLabel('SOMETHING_NEW')).toBe('Something new')
  })
})

import { insertMention, mentionIdsIn } from './tasks.logic'

describe('mentions', () => {
  it('adds @Name on a new word with a trailing space', () => {
    expect(insertMention('', 'Sam Dube')).toBe('@Sam Dube ')
    expect(insertMention('Please check', 'Sam Dube')).toBe('Please check @Sam Dube ')
    expect(insertMention('Please check ', 'Sam Dube')).toBe('Please check @Sam Dube ')
  })
  const sam = { id: 'u1', name: 'Sam Dube' }, lee = { id: 'u2', name: 'Lerato Nkosi' }
  it('sends only the people still mentioned in the text', () => {
    expect(mentionIdsIn('Hi @Sam Dube please look', [sam, lee])).toEqual(['u1'])
    expect(mentionIdsIn('no one here', [sam, lee])).toEqual([])
  })
  it('lists a person once', () => { expect(mentionIdsIn('@Sam Dube and @Sam Dube', [sam, sam])).toEqual(['u1']) })
})
