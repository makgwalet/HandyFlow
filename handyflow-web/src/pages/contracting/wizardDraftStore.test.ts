import { describe, expect, it } from 'vitest'
import { DRAFT_MAX_AGE_MS, draftFromContract, isWorthSaving, parseDraft, serializeDraft } from './wizardDraftStore'
import { buildContractPayload, emptyDraft, emptyParty, readinessNotes } from './wizardRules'

const NOW = Date.UTC(2026, 11, 13, 12, 0, 0)

describe('copying a contract into the wizard', () => {
  const src = {
    id: 'c1', contractNumber: 'CTR-1', title: 'Cleaning SLA', contractType: 'SERVICE_LEVEL', status: 'SIGNED', body: '<p>Terms</p>', templateId: 't1',
    valueAmount: 1200, currency: 'USD', startDate: '2026-01-01', endDate: '2026-12-31', autoRenew: true, renewalNoticeDays: 60, notes: 'n',
    parties: [{ id: 'p1', partyType: 'COMPANY', partyRole: 'CLIENT', fullName: 'Jo', companyName: 'Acme', email: 'jo@acme.co', phone: '', signingOrder: 2, signingStatus: 'SIGNED', signedAt: '2026-02-01' }],
  }
  it('keeps type, wording, value, parties and notes, but not dates, template, status or ID numbers', () => {
    const d = draftFromContract(src)
    expect(d).toMatchObject({ source: 'SCRATCH', templateId: '', title: 'Copy of Cleaning SLA', contractType: 'SERVICE_LEVEL', body: '<p>Terms</p>',
      valueAmount: '1200', currency: 'USD', startDate: '', endDate: '', autoRenew: true, renewalNoticeDays: '60', notes: 'n' })
    expect(d.parties).toEqual([{ partyType: 'COMPANY', partyRole: 'CLIENT', fullName: 'Jo', companyName: 'Acme', email: 'jo@acme.co', phone: '', idNumber: '', signingOrder: '2' }])
  })
  it('sends the copied wording when the draft is saved', () => {
    expect(buildContractPayload(draftFromContract(src))).toMatchObject({ body: '<p>Terms</p>', templateId: null })
    expect(buildContractPayload({ ...emptyDraft(), title: 'X' }).body).toBeNull()
  })
})

describe('keeping a half-finished wizard', () => {
  it('only keeps drafts where something was typed', () => {
    expect(isWorthSaving(emptyDraft())).toBe(false)
    expect(isWorthSaving({ ...emptyDraft(), title: 'Deal' })).toBe(true)
    expect(isWorthSaving({ ...emptyDraft(), parties: [{ ...emptyParty(), fullName: 'Jo' }] })).toBe(true)
  })
  it('reads back what it saved, and nothing old, broken or from the future', () => {
    const d = { ...emptyDraft(), title: 'Deal' }
    expect(parseDraft(serializeDraft(d, NOW - 1000), NOW)?.draft.title).toBe('Deal')
    expect(parseDraft(serializeDraft(d, NOW - DRAFT_MAX_AGE_MS - 1), NOW)).toBeNull()
    expect(parseDraft(serializeDraft(d, NOW + 3_600_000), NOW)).toBeNull()
    expect(parseDraft('not json', NOW)).toBeNull()
    expect(parseDraft('{"savedAt":1,"draft":{}}', NOW)).toBeNull()
    expect(parseDraft(null, NOW)).toBeNull()
  })
  it('fills fields an older saved draft did not have', () => {
    const old = JSON.stringify({ savedAt: NOW, draft: { title: 'T', contractType: 'NDA', parties: [] } })
    expect(parseDraft(old, NOW)?.draft.currency).toBe('ZAR')
  })
})

describe('wizard readiness notes', () => {
  it('warns about an agreement the law keeps out of e-signing', () => {
    const d = { ...emptyDraft(), title: 'Last Will and Testament', startDate: '2027-01-01', endDate: '2027-12-31' }
    expect(readinessNotes(d, []).some(n => n.includes('does not allow to be signed electronically'))).toBe(true)
  })
})
