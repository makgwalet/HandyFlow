import { describe, it, expect } from 'vitest'
import { matrixPriority, needsOverrideReason, validateClassification, portalSubmitUrl, typeLabel, levelLabel, ticketIdFromParam, validateCategory, categoryUsage, csatLabel, recordKindLabel, recordStatusLabel, validateRecordDraft, transitionNeeds, linkedTicketsLabel, conflictsLabel, toLocalInput, fromLocalInput, type RecordDraft, presetRange, reportPeriodProblem, hoursLabel, percentLabel, barPercent, triggerLabel, automationActionProblem, validateAutomation, conditionSummary, outcomeLabel, type AutomationDraft } from './desk.logic'
import { updateText } from './desk.logic'

const grid = [
  { impact: 'HIGH', urgency: 'HIGH', priority: 'URGENT' },
  { impact: 'LOW', urgency: 'LOW', priority: 'LOW' },
]

describe('desk logic', () => {
  it('reads the grid', () => {
    expect(matrixPriority(grid, 'HIGH', 'HIGH')).toBe('URGENT')
    expect(matrixPriority(grid, 'HIGH', '')).toBeNull()
    expect(matrixPriority(undefined, 'HIGH', 'HIGH')).toBeNull()
    expect(matrixPriority(grid, 'MEDIUM', 'MEDIUM')).toBeNull()
  })

  it('asks for a reason only when the chosen priority differs from the grid', () => {
    expect(needsOverrideReason('URGENT', 'URGENT')).toBe(false)
    expect(needsOverrideReason('URGENT', 'LOW')).toBe(true)
    expect(needsOverrideReason(null, 'LOW')).toBe(false)
  })

  it('validates classification like the server', () => {
    expect(validateClassification('HIGH', '', null, 'NORMAL', '')).toMatch(/both impact and urgency/)
    expect(validateClassification('HIGH', 'HIGH', 'URGENT', 'LOW', ' ')).toMatch(/reason/)
    expect(validateClassification('HIGH', 'HIGH', 'URGENT', 'LOW', 'Customer agreed')).toBeNull()
    expect(validateClassification('', '', null, 'NORMAL', '')).toBeNull()
  })

  it('builds the portal address', () => {
    expect(portalSubmitUrl('https://app.example.com/', 'acme')).toBe('https://app.example.com/support/new/acme')
    expect(portalSubmitUrl('https://x', null)).toBeNull()
    expect(portalSubmitUrl('https://x', '  ')).toBeNull()
    expect(portalSubmitUrl('https://x', 'a b')).toBe('https://x/support/new/a%20b')
  })

  it('labels', () => {
    expect(typeLabel('VENDOR_QUERY')).toBe('Vendor query')
    expect(typeLabel(null)).toBe('—')
    expect(levelLabel('MEDIUM')).toBe('Medium')
  })
})

import { validateCalendar, toggleDay, dueLabel, type BusinessCalendar } from './desk.logic'

const cal: BusinessCalendar = { timeZone: 'Africa/Johannesburg', workStart: '08:00', workEnd: '17:00', workDays: ['MON', 'TUE'], useBusinessHours: true, holidays: [] }

describe('business calendar', () => {
  it('accepts a good calendar', () => { expect(validateCalendar(cal)).toBeNull() })

  it('rejects what the server rejects', () => {
    expect(validateCalendar({ ...cal, timeZone: ' ' })).toMatch(/time zone/i)
    expect(validateCalendar({ ...cal, workStart: '8am' })).toMatch(/08:00/)
    expect(validateCalendar({ ...cal, workStart: '17:00', workEnd: '08:00' })).toMatch(/end after/)
    expect(validateCalendar({ ...cal, workDays: [] })).toMatch(/working day/)
    expect(validateCalendar({ ...cal, holidays: [{ date: '', name: 'X' }] })).toMatch(/date/)
    expect(validateCalendar({ ...cal, holidays: [{ date: '2026-12-25', name: ' ' }] })).toMatch(/name/)
    expect(validateCalendar({ ...cal, holidays: [{ date: '2026-12-25', name: 'A' }, { date: '2026-12-25', name: 'B' }] })).toMatch(/twice/)
  })

  it('toggles days in week order', () => {
    expect(toggleDay(['MON', 'WED'], 'TUE')).toEqual(['MON', 'TUE', 'WED'])
    expect(toggleDay(['MON', 'WED'], 'MON')).toEqual(['WED'])
  })

  it('words the time left', () => {
    const now = new Date('2026-12-02T10:00:00Z').getTime()
    expect(dueLabel(null, now)).toBe('—')
    expect(dueLabel('2026-12-02T12:00:00Z', now)).toBe('2h left')
    expect(dueLabel('2026-12-02T07:00:00Z', now)).toBe('3h overdue')
    expect(dueLabel('2026-12-05T10:00:00Z', now)).toBe('3d left')
  })
})

import { validateRules, eventLabel, complianceLabel } from './desk.logic'

describe('sla warnings', () => {
  it('validates rules like the server', () => {
    expect(validateRules([])).toBeNull()
    expect(validateRules([{ clock: 'RESOLUTION', percent: 80, notifyTarget: 'ADMIN' }])).toBeNull()
    expect(validateRules([{ clock: 'RESOLUTION', percent: 0, notifyTarget: 'ADMIN' }])).toMatch(/1 to 99/)
    expect(validateRules([{ clock: 'RESOLUTION', percent: 100, notifyTarget: 'ADMIN' }])).toMatch(/1 to 99/)
    expect(validateRules([{ clock: 'RESOLUTION', percent: 50.5, notifyTarget: 'ADMIN' }])).toMatch(/whole number/)
    expect(validateRules([{ clock: 'RESOLUTION', percent: 80, notifyTarget: 'ADMIN' }, { clock: 'RESOLUTION', percent: 80, notifyTarget: 'ASSIGNEE' }])).toMatch(/already has/)
    expect(validateRules(Array.from({ length: 11 }, (_, i) => ({ clock: 'RESOLUTION', percent: i + 1, notifyTarget: 'ADMIN' })))).toMatch(/at most 10/)
  })

  it('words history entries', () => {
    expect(eventLabel({ clock: 'RESOLUTION', kind: 'WARNING', percent: 80, at: '' })).toBe('Warning: 80% of resolution time used')
    expect(eventLabel({ clock: 'FIRST_RESPONSE', kind: 'BREACH', percent: 100, at: '' })).toBe('Missed the first response deadline')
  })

  it('words compliance', () => {
    expect(complianceLabel(null)).toBe('—')
    expect(complianceLabel(undefined)).toBe('—')
    expect(complianceLabel(93.5)).toBe('93.5%')
    expect(complianceLabel(0)).toBe('0%')
  })
})

import { keyFromLabel, validateItemDraft, validateAnswers, cleanAnswers, portalCatalogueUrl, decisionError, approvalLabel, type CatalogueField } from './desk.logic'

describe('service catalogue', () => {
  const model: CatalogueField = { key: 'model', label: 'Model', type: 'SELECT', required: true, options: ['Standard', 'Developer'] }
  const start: CatalogueField = { key: 'start', label: 'Start date', type: 'DATE', required: true }
  const qty: CatalogueField = { key: 'qty', label: 'Quantity', type: 'NUMBER', required: false }

  it('makes unique question keys', () => {
    expect(keyFromLabel('Laptop model', [])).toBe('laptop_model')
    expect(keyFromLabel('Laptop model', ['laptop_model'])).toBe('laptop_model_2')
    expect(keyFromLabel('2nd choice!', [])).toBe('q_2nd_choice')
    expect(keyFromLabel('???', [])).toBe('question')
  })

  it('checks the item draft', () => {
    const ok = { name: 'New laptop', requiresApproval: false, approverId: null, form: [model] }
    expect(validateItemDraft(ok)).toBeNull()
    expect(validateItemDraft({ ...ok, name: ' ' })).toMatch(/name/)
    expect(validateItemDraft({ ...ok, requiresApproval: true })).toMatch(/approves/)
    expect(validateItemDraft({ ...ok, requiresApproval: true, approverId: 'u1' })).toBeNull()
    expect(validateItemDraft({ ...ok, form: [{ ...model, options: ['One'] }] })).toMatch(/two choices/)
    expect(validateItemDraft({ ...ok, form: [{ ...model, options: ['A', 'A'] }] })).toMatch(/twice/)
    expect(validateItemDraft({ ...ok, form: [model, model] })).toMatch(/share the key/)
    expect(validateItemDraft({ ...ok, form: [{ ...model, label: '' }] })).toMatch(/label/)
  })

  it('checks answers like the server', () => {
    const form = [model, start, qty]
    expect(validateAnswers(form, { model: 'Standard', start: '2026-12-15' })).toBeNull()
    expect(validateAnswers(form, { start: '2026-12-15' })).toBe('Model is required.')
    expect(validateAnswers(form, { model: 'Gaming', start: '2026-12-15' })).toMatch(/choices/)
    expect(validateAnswers(form, { model: 'Standard', start: '15/12/2026' })).toMatch(/date/)
    expect(validateAnswers(form, { model: 'Standard', start: '2026-12-15', qty: 'two' })).toMatch(/number/)
    expect(validateAnswers(form, { model: 'Standard', start: '2026-12-15', qty: '2.5' })).toBeNull()
    expect(validateAnswers([{ key: 'ok', label: 'OK', type: 'YES_NO', required: false }], { ok: 'maybe' })).toMatch(/Yes or No/)
  })

  it('keeps only given answers', () => {
    expect(cleanAnswers([model, start, qty], { model: ' Standard ', start: '', qty: '3' })).toEqual({ model: 'Standard', qty: '3' })
  })

  it('builds the portal catalogue link and decision messages', () => {
    expect(portalCatalogueUrl('https://x.test/', 'acme')).toBe('https://x.test/support/catalogue/acme')
    expect(portalCatalogueUrl('https://x.test', null)).toBeNull()
    expect(decisionError(true, '')).toBeNull()
    expect(decisionError(false, '  ')).toMatch(/reason/)
    expect(decisionError(false, 'No budget')).toBeNull()
    expect(approvalLabel('PENDING')).toBe('Waiting for approval')
    expect(approvalLabel(undefined)).toBe('—')
  })
})

import { formatSize, validateFile, scanLabel } from './desk.logic'

describe('attachments', () => {
  it('formats sizes', () => {
    expect(formatSize(500)).toBe('500 B')
    expect(formatSize(2048)).toBe('2 KB')
    expect(formatSize(2.5 * 1024 * 1024)).toBe('2.5 MB')
    expect(formatSize(-1)).toBe('—')
  })

  it('checks a chosen file before sending', () => {
    expect(validateFile({ name: 'a.pdf', size: 1000 }, true)).toBeNull()
    expect(validateFile({ name: 'a.PDF', size: 1000 }, false)).toBeNull()
    expect(validateFile({ name: 'a.pdf', size: 0 }, false)).toMatch(/empty/)
    expect(validateFile({ name: 'a.exe', size: 1000 }, false)).toMatch(/Attach a PDF/)
    expect(validateFile({ name: 'noext', size: 1000 }, false)).toMatch(/Attach a PDF/)
    expect(validateFile({ name: 'a.pdf', size: 6 * 1024 * 1024 }, true)).toMatch(/maximum 5 MB/)
    expect(validateFile({ name: 'a.pdf', size: 6 * 1024 * 1024 }, false)).toBeNull()
    expect(validateFile({ name: 'a.pdf', size: 11 * 1024 * 1024 }, false)).toMatch(/maximum 10 MB/)
    expect(scanLabel('CLEAN')).toBe('Scanned')
    expect(scanLabel('SKIPPED')).toBe('Not scanned')
  })
})

import { kbNextStatuses, validateArticle, suggestQuery, kbArticleUrl, helpfulLabel } from './desk.logic'

describe('knowledge base', () => {
  it('follows the article lifecycle', () => {
    expect(kbNextStatuses('DRAFT')).toEqual(['PUBLISHED'])
    expect(kbNextStatuses('PUBLISHED')).toEqual(['ARCHIVED', 'DRAFT'])
    expect(kbNextStatuses('ARCHIVED')).toEqual(['DRAFT'])
    expect(kbNextStatuses('???')).toEqual([])
  })

  it('checks the article form', () => {
    expect(validateArticle({ title: 'Reset', summary: '', body: 'Steps' })).toBeNull()
    expect(validateArticle({ title: ' ', summary: '', body: 'Steps' })).toMatch(/title/)
    expect(validateArticle({ title: 'T', summary: '', body: '  ' })).toMatch(/article text/)
    expect(validateArticle({ title: 'T', summary: 'x'.repeat(501), body: 'b' })).toMatch(/summary/)
    expect(validateArticle({ title: 'T', summary: '', body: 'b'.repeat(20001) })).toMatch(/too long/)
  })

  it('only suggests articles for a subject with some substance', () => {
    expect(suggestQuery('printer')).toBeNull()
    expect(suggestQuery('my printer is broken')).toBe('printer broken')
    expect(suggestQuery('Wifi password reset!')).toBe('wifi password reset')
  })

  it('builds links and vote labels', () => {
    expect(kbArticleUrl('https://x.test/', 'acme', 'a1')).toBe('https://x.test/support/kb/acme/a1')
    expect(kbArticleUrl('https://x.test', '', 'a1')).toBeNull()
    expect(helpfulLabel(0, 0)).toBeNull()
    expect(helpfulLabel(5, 1)).toBe('83% found this helpful (6 votes)')
    expect(helpfulLabel(1, 0)).toBe('100% found this helpful (1 vote)')
  })
})

import { cleanPrefix, exampleTicketNumber, validateTicketSettings, reopenedLabel } from './desk.logic'

describe('ticket numbers and reopening settings', () => {
  it('cleans the prefix', () => {
    expect(cleanPrefix(' hd ')).toBe('HD')
    expect(cleanPrefix('H')).toBeNull()
    expect(cleanPrefix('H1')).toBeNull()
    expect(cleanPrefix('TOOLONGX')).toBeNull()
  })
  it('previews a number', () => {
    expect(exampleTicketNumber('hd', 2026)).toBe('HD-2026-000123')
    expect(exampleTicketNumber('x', 2026)).toBeNull()
  })
  it('validates the settings', () => {
    expect(validateTicketSettings('HD', 7)).toBeNull()
    expect(validateTicketSettings('HD', 0)).toBeNull()
    expect(validateTicketSettings('1', 7)).toContain('prefix')
    expect(validateTicketSettings('HD', 91)).toContain('window')
    expect(validateTicketSettings('HD', 2.5)).toContain('window')
  })
  it('labels reopenings', () => {
    expect(reopenedLabel(0)).toBeNull()
    expect(reopenedLabel(undefined)).toBeNull()
    expect(reopenedLabel(1)).toBe('Reopened once')
    expect(reopenedLabel(3)).toBe('Reopened 3 times')
  })
})

import { toggleId, validateRestriction, restrictionLabel, validateTeam } from './desk.logic'

describe('teams and confidential tickets', () => {
  it('toggles ids', () => {
    expect(toggleId(['a'], 'b')).toEqual(['a', 'b'])
    expect(toggleId(['a', 'b'], 'a')).toEqual(['b'])
  })
  it('needs a category only when confidential', () => {
    expect(validateRestriction(false, '', 0)).toBeNull()
    expect(validateRestriction(true, '', 0)).toContain('category')
    expect(validateRestriction(true, 'HR', 3)).toBeNull()
    expect(validateRestriction(true, 'HR', 26)).toContain('at most')
  })
  it('labels', () => {
    expect(restrictionLabel('PAYROLL')).toBe('Confidential (Payroll)')
    expect(restrictionLabel(null)).toBe('Confidential')
  })
  it('checks team names', () => {
    expect(validateTeam('  ')).toContain('name')
    expect(validateTeam('Support')).toBeNull()
    expect(validateTeam('x'.repeat(101))).toContain('100')
  })
})

import { meterText, metersNeedingAttention, usageBanner, type UsageMeter } from './desk.logic'

const m = (p: Partial<UsageMeter>): UsageMeter => ({ key: 'DESK_TICKETS', label: 'Tickets this month', unit: 'tickets', used: 10, limit: 200, percent: 5, level: 'NONE', metered: true, ...p })

describe('usage meters', () => {
  it('words a meter', () => {
    expect(meterText(m({ used: 170, percent: 85 }))).toBe('170 of 200 tickets (85%)')
    expect(meterText(m({ limit: null, percent: null }))).toContain('no limit')
    expect(meterText(m({ metered: false }))).toBe('Not counted yet')
  })
  it('picks the meters near a limit, fullest first', () => {
    const list = [m({ key: 'a', level: 'NEAR_LIMIT', percent: 85 }), m({ key: 'b', level: 'AT_LIMIT', percent: 100 }), m({ key: 'c' }), m({ key: 'd', level: 'AT_LIMIT', metered: false })]
    expect(metersNeedingAttention(list).map(x => x.key)).toEqual(['b', 'a'])
  })
  it('only warns when something is near a limit', () => {
    expect(usageBanner([m({})])).toBeNull()
    expect(usageBanner([m({ level: 'CLOSE_TO_LIMIT', used: 185, percent: 92 })])).toContain('close to')
    expect(usageBanner([m({ level: 'AT_LIMIT', used: 200, percent: 100 })])).toContain('reached')
  })
})

describe('staff ticket links', () => {
  it('reads a ticket id from the link', () => {
    expect(ticketIdFromParam('3F2504E0-4F89-41D3-9A0C-0305E82C3301')).toBe('3f2504e0-4f89-41d3-9a0c-0305e82c3301')
    expect(ticketIdFromParam(' 3f2504e0-4f89-41d3-9a0c-0305e82c3301 ')).toBe('3f2504e0-4f89-41d3-9a0c-0305e82c3301')
  })
  it('refuses anything else', () => {
    expect(ticketIdFromParam('not-an-id')).toBeNull()
    expect(ticketIdFromParam('')).toBeNull()
    expect(ticketIdFromParam(undefined)).toBeNull()
    expect(ticketIdFromParam('../settings')).toBeNull()
  })
})

describe('categories', () => {
  it('accepts a good category', () => {
    expect(validateCategory('Billing', '#1A2B3C', 10)).toBeNull()
    expect(validateCategory('Billing', '', 0)).toBeNull()
  })
  it('refuses a missing name, a bad colour and a bad order', () => {
    expect(validateCategory('  ', '', 0)).toContain('name')
    expect(validateCategory('x'.repeat(101), '', 0)).toContain('100')
    expect(validateCategory('A', 'red', 0)).toContain('colour')
    expect(validateCategory('A', '', -1)).toContain('order')
    expect(validateCategory('A', '', 1.5)).toContain('order')
  })
  it('words how much a category is used', () => {
    expect(categoryUsage(0)).toBe('Not used yet')
    expect(categoryUsage(1)).toBe('Used on 1 ticket')
    expect(categoryUsage(12)).toBe('Used on 12 tickets')
  })
})

describe('customer rating label', () => {
  it('shows the average with the number of ratings', () => {
    expect(csatLabel(4.3, 12)).toBe('4.3 (12)')
    expect(csatLabel(5, 1)).toBe('5.0 (1)')
  })
  it('shows a dash when nobody has rated', () => {
    expect(csatLabel(null, 0)).toBe('—')
    expect(csatLabel(undefined, undefined)).toBe('—')
  })
})

describe('desk records', () => {
  const draft: RecordDraft = { kind: 'PROBLEM', title: 'Printers drop off', severity: '', changeType: 'NORMAL', risk: 'LOW',
    plannedStart: '', plannedEnd: '', approverId: '', implementationPlan: '', backoutPlan: '', testPlan: '' }

  it('names kinds and statuses', () => {
    expect(recordKindLabel('MAJOR_INCIDENT')).toBe('major incident')
    expect(recordStatusLabel('KNOWN_ERROR')).toBe('Known error')
  })

  it('checks a new record', () => {
    expect(validateRecordDraft(draft)).toBeNull()
    expect(validateRecordDraft({ ...draft, title: '  ' })).toMatch(/title/)
    expect(validateRecordDraft({ ...draft, title: 'x'.repeat(201) })).toMatch(/200/)
    expect(validateRecordDraft({ ...draft, kind: 'MAJOR_INCIDENT' })).toMatch(/severe/)
    expect(validateRecordDraft({ ...draft, kind: 'MAJOR_INCIDENT', severity: 'SEV1' })).toBeNull()
    expect(validateRecordDraft({ ...draft, kind: 'CHANGE', plannedStart: '2026-12-10T20:00', plannedEnd: '2026-12-10T19:00' })).toMatch(/after/)
    expect(validateRecordDraft({ ...draft, kind: 'CHANGE', plannedStart: '2026-12-10T20:00', plannedEnd: '2026-12-10T21:00' })).toBeNull()
  })

  it('asks for a note up front when the server will need one', () => {
    expect(transitionNeeds('CHANGE', 'IMPLEMENTING', 'FAILED')).toMatch(/what happened/)
    expect(transitionNeeds('CHANGE', 'APPROVED', 'CANCELLED')).not.toBeNull()
    expect(transitionNeeds('MAJOR_INCIDENT', 'DECLARED', 'CLOSED')).not.toBeNull()
    expect(transitionNeeds('PROBLEM', 'NEW', 'INVESTIGATING')).toBeNull()
  })

  it('describes linked tickets, including ones the viewer cannot see', () => {
    expect(linkedTicketsLabel(1, 0)).toBe('1 ticket')
    expect(linkedTicketsLabel(3, 0)).toBe('3 tickets')
    expect(linkedTicketsLabel(2, 1)).toBe('3 tickets (1 you cannot see)')
  })

  it('describes clashes in the change calendar', () => {
    expect(conflictsLabel([])).toBeNull()
    expect(conflictsLabel(['CHG-2026-000002', 'CHG-2026-000003'])).toBe('Overlaps with CHG-2026-000002, CHG-2026-000003')
  })

  it('converts between the date field and the server', () => {
    expect(fromLocalInput('')).toBeNull()
    expect(fromLocalInput('nonsense')).toBeNull()
    const iso = fromLocalInput('2026-12-10T20:00') as string
    expect(toLocalInput(iso)).toBe('2026-12-10T20:00')
    expect(toLocalInput(null)).toBe('')
  })
})

describe('desk reports', () => {
  const today = new Date(2026, 11, 2)

  it('builds preset ranges ending today', () => {
    expect(presetRange(30, today)).toEqual({ from: '2026-11-03', to: '2026-12-02' })
    expect(presetRange(1, today)).toEqual({ from: '2026-12-02', to: '2026-12-02' })
  })

  it('checks the period', () => {
    expect(reportPeriodProblem('', '2026-12-01', today)).toMatch(/Choose/)
    expect(reportPeriodProblem('2026-12-02', '2026-12-01', today)).toMatch(/before/)
    expect(reportPeriodProblem('2026-12-01', '2026-12-03', today)).toMatch(/future/)
    expect(reportPeriodProblem('2025-01-01', '2026-12-02', today)).toMatch(/366/)
    expect(reportPeriodProblem('2026-11-01', '2026-12-02', today)).toBeNull()
  })

  it('words durations and percentages', () => {
    expect(hoursLabel(null)).toBe('—')
    expect(hoursLabel(0.5)).toBe('30 min')
    expect(hoursLabel(5.25)).toBe('5.3 h')
    expect(hoursLabel(72)).toBe('3.0 days')
    expect(percentLabel(null)).toBe('—')
    expect(percentLabel(93)).toBe('93%')
  })

  it('sizes bars', () => {
    expect(barPercent(0, 10)).toBe(0)
    expect(barPercent(10, 10)).toBe(100)
    expect(barPercent(1, 1000)).toBe(2)
    expect(barPercent(5, 0)).toBe(0)
  })
})

describe('desk automation', () => {
  const draft: AutomationDraft = { name: 'Route printers', trigger: 'TICKET_CREATED', channel: '', ticketType: '', priority: '', categoryId: '',
    textContains: 'printer', newStatus: '', actions: [{ type: 'ASSIGN_USER', userId: 'u1' }] }

  it('names triggers and outcomes', () => {
    expect(triggerLabel('CUSTOMER_REPLIED')).toBe('A customer replies')
    expect(outcomeLabel('PARTIAL')).toBe('Partly done')
    expect(outcomeLabel('FAILED')).toBe('Failed')
  })

  it('checks each kind of action', () => {
    expect(automationActionProblem({ type: 'ASSIGN_USER' })).not.toBeNull()
    expect(automationActionProblem({ type: 'ASSIGN_USER', userId: 'u' })).toBeNull()
    expect(automationActionProblem({ type: 'SET_PRIORITY', priority: 'HUGE' })).not.toBeNull()
    expect(automationActionProblem({ type: 'SET_PRIORITY', priority: 'HIGH' })).toBeNull()
    expect(automationActionProblem({ type: 'ADD_NOTE', text: ' ' })).not.toBeNull()
    expect(automationActionProblem({ type: 'NOPE' })).not.toBeNull()
  })

  it('checks a whole rule', () => {
    expect(validateAutomation(draft)).toBeNull()
    expect(validateAutomation({ ...draft, name: ' ' })).toMatch(/name/)
    expect(validateAutomation({ ...draft, actions: [] })).toMatch(/at least one/)
    expect(validateAutomation({ ...draft, newStatus: 'RESOLVED' })).toMatch(/status change/)
    expect(validateAutomation({ ...draft, trigger: 'STATUS_CHANGED', newStatus: 'RESOLVED' })).toBeNull()
    expect(validateAutomation({ ...draft, actions: [{ type: 'ASSIGN_USER', userId: 'a' }, { type: 'ASSIGN_USER', userId: 'b' }] })).toMatch(/once/)
    const note = { type: 'ADD_NOTE', text: 'x' }
    expect(validateAutomation({ ...draft, actions: [note, note, note] })).toBeNull()
    expect(validateAutomation({ ...draft, actions: [note, note, note, note, note, note] })).toMatch(/at most 5/)
  })

  it('describes conditions in words', () => {
    expect(conditionSummary({})).toBe('for every ticket')
    expect(conditionSummary({ priority: 'HIGH', textContains: 'printer' })).toBe('when priority is high and the text contains "printer"')
    expect(conditionSummary({ newStatus: 'WAITING_ON_CUSTOMER' })).toBe('when the new status is waiting on customer')
  })
})

describe('updateText', () => {
  it('puts status moves in plain words and keeps the note', () => {
    expect(updateText('STATUS', 'NEW to INVESTIGATING')).toBe('New to investigating')
    expect(updateText('STATUS', 'KNOWN_ERROR to RESOLVED: patched')).toBe('Known error to resolved: patched')
  })
  it('leaves notes and other lines alone', () => {
    expect(updateText('NOTE', 'NEW to INVESTIGATING')).toBe('NEW to INVESTIGATING')
    expect(updateText('STATUS', 'Approved: fine')).toBe('Approved: fine')
  })
})
