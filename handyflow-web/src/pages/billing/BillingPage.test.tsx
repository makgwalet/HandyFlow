import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { BillingPage } from './BillingPage'

let trialEndsAt: string | null
let mine: unknown[], overview: Record<string, unknown>
const next = { from: '2027-02-01', afterTrial: false, total: { exVat: '2626.15', vat: '393.92', incVat: '3020.07' }, lines: [] }
beforeEach(() => {
  mine = []; overview = { status: 'ACTIVE', balance: '0.00', trialEndsAt: null, next, overdue: null, changes: [] }
  api.delete.mockReset().mockResolvedValue({})
  api.get.mockImplementation((u: string) => Promise.resolve({ data:
    u.endsWith('/activation-preview') ? { moduleKey: 'fleet', trialEndsAt }
    : u.endsWith('/modules') ? [{ id: '1', key: 'fleet', name: 'Fleet', description: 'Vehicles', monthlyPrice: 299, currency: 'ZAR', category: 'Industry', sortOrder: 1, trialDays: 30 }]
    : u.endsWith('/card') ? { available: false, method: null } : u.endsWith('/overview') ? overview : u.endsWith('/mine') ? mine : { status: 'ACTIVE', planDisplayName: 'Essential', currentPeriodEnd: '2027-01-01T00:00:00Z', priceInRands: 599 } }))
})
afterEach(cleanup)

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><BillingPage /></MemoryRouter></QueryClientProvider>)

async function add() {
  show()
  fireEvent.click(screen.getByRole('button', { name: /Add Apps/ }))
  fireEvent.click(await screen.findByRole('button', { name: /^Add$/ }))
}

describe('adding an app', () => {
  it('says when the trial ends', async () => {
    trialEndsAt = '2027-01-25T10:00:00Z'; await add()
    expect(await screen.findByText(/Free until 25 Jan 2027, then R 299\/mo if you subscribe/)).toBeTruthy()
  })
  it('does not promise a free trial that has been used: billing starts now', async () => {
    trialEndsAt = null; await add()
    expect(await screen.findByText('R 299/mo, starting now')).toBeTruthy()
    expect(screen.getByText(/free trial of this app has been used/)).toBeTruthy()
  })
})

describe('what the company pays', () => {
  const text = () => document.body.textContent!.replace(/\u00a0|\u202f/g, ' ')

  it('shows the next invoice as the server works it out, with VAT, and never "after trial" on a paying account (M3, M4)', async () => {
    mine = [{ moduleKey: 'fleet', moduleName: 'Fleet', monthlyPrice: 299, status: 'ACTIVE', activatedAt: '2026-11-10T08:00:00Z', trialEndsAt: null }]
    show()
    expect(await screen.findByText('Next invoice, 01 Feb 2027')).toBeTruthy()
    expect(text()).toMatch(/R 3.?020[.,]07 incl\. VAT/)
    expect(text()).not.toMatch(/after trial/i)
    expect(await screen.findByText(/Active since 10 Nov 2026/)).toBeTruthy()
    expect(text()).not.toMatch(/renews/)
  })
  it('says what a company in its trial would pay afterwards', async () => {
    overview.next = { ...next, afterTrial: true }; show()
    expect(await screen.findByText('After trial, per month')).toBeTruthy()
  })
  it('says what is overdue and until when everything still works', async () => {
    overview.balance = '3020.07'; overview.overdue = { since: '2027-03-05T00:00:00Z', readOnlyFrom: '2027-03-12T00:00:00Z', access: 'FULL' }; show()
    expect((await screen.findByRole('alert')).textContent).toMatch(/before 12 Mar 2027/)
  })
  it('a change that has not started can be undone', async () => {
    overview.changes = [{ id: 'c1', kind: 'REMOVE_MODULE', moduleKey: 'fleet', tier: null, effectiveOn: '2027-03-01' }]; show()
    expect(await screen.findByText(/Fleet ends on 01 Mar 2027/)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Undo' }))
    await vi.waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/billing/changes/c1'))
  })
})
