// Copying an existing contract into the wizard, and keeping a half-finished wizard so a closed tab does not lose it. Pure; the wizard
// does the reading and writing of browser storage.
import { emptyDraft, type WizardDraft, type WizardParty } from './wizardRules'
import type { ContractRow } from './contractingApi'

export const DRAFT_KEY = 'hf-contract-wizard-draft'
export const DRAFT_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000

type CopySource = ContractRow & { currency?: string | null }

/**
 * A new draft that starts from an existing contract: same type, wording, value, parties and notes. Dates are left empty (a copy is
 * usually for a new period). Nothing about signing, status or number comes across. The wording is copied as it stands, not re-made from
 * its template, so a template withdrawn since then does not stop the copy.
 */
export function draftFromContract(c: CopySource): WizardDraft {
  const parties: WizardParty[] = (c.parties ?? []).map(p => ({
    partyType: p.partyType || 'INDIVIDUAL', partyRole: p.partyRole || 'COUNTERPARTY', fullName: p.fullName ?? '', companyName: p.companyName ?? '',
    email: p.email ?? '', phone: p.phone ?? '', idNumber: '', signingOrder: String(p.signingOrder || 1),
  }))
  return {
    ...emptyDraft(),
    source: 'SCRATCH',
    title: `Copy of ${c.title}`.slice(0, 200),
    contractType: c.contractType || 'OTHER',
    body: c.body ?? undefined,
    parties,
    valueAmount: c.valueAmount != null ? String(c.valueAmount) : '',
    currency: c.currency || 'ZAR',
    autoRenew: !!c.autoRenew,
    renewalNoticeDays: String(c.renewalNoticeDays ?? 30),
    notes: c.notes ?? '',
  }
}

/** Worth keeping: the person typed something. */
export function isWorthSaving(d: WizardDraft): boolean {
  return d.title.trim() !== '' || d.parties.some(p => p.fullName.trim() !== '') || d.notes.trim() !== ''
}

export interface SavedDraft { savedAt: number; draft: WizardDraft }

export function serializeDraft(d: WizardDraft, now: number): string {
  return JSON.stringify({ savedAt: now, draft: d } satisfies SavedDraft)
}

/** Reads what was saved. Anything that is not a recent, well-formed draft gives null. */
export function parseDraft(text: string | null | undefined, now: number): SavedDraft | null {
  if (!text) return null
  try {
    const o = JSON.parse(text) as Partial<SavedDraft>
    if (!o || typeof o.savedAt !== 'number' || now - o.savedAt > DRAFT_MAX_AGE_MS || o.savedAt > now + 60_000) return null
    const d = o.draft as Partial<WizardDraft> | undefined
    if (!d || typeof d.title !== 'string' || !Array.isArray(d.parties) || typeof d.contractType !== 'string') return null
    return { savedAt: o.savedAt, draft: { ...emptyDraft(), ...d } as WizardDraft }
  } catch { return null }
}
