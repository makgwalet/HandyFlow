// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { PrivacyPage } from './PrivacyPage'

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
let rights: string[] = []
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => rights.includes(p) }))

const visit = (id: string, o = {}) => ({ id, emergency: false, staff: 'sam@handyflow.co.za', approvedBy: null, ticket: 'HF-1', reason: 'The list stays empty', modules: ['crm'], shows: [], from: '2026-12-27T08:00:00Z', until: '2026-12-27T08:30:00Z', ended: '2026-12-27T08:20:00Z', open: false, told: null, review: null, looks: [], ...o })
let answers: Record<string, unknown>
beforeEach(() => {
  rights = ['PRIVACY_MANAGE']
  answers = {
    '/support-access': [visit('a', { open: true, ended: null, looks: [{ module: 'crm', path: '/api/v1/crm/customers', times: 2, first: '2026-12-27T08:01:00Z', last: '2026-12-27T08:02:00Z', refused: null }] }), visit('b', { emergency: true, approvedBy: 'thandi@handyflow.co.za', ticket: null, shows: ['PAYROLL'] })],
    '/support-visibility': [], '/exports': [], '/closure': null, '/notices': [], '/ai/calls': { items: [], nextCursor: null },
    '/ai': [{ about: { key: 'CLINIC_LAB', name: 'Lab results', module: 'clinic', purpose: 'Explains a result', sends: 'The values', provider: 'Anthropic', country: 'United States' }, on: false, changedBy: null, changedAt: null, asked30Days: 0 }],
  }
  api.get.mockImplementation((url: string) => Promise.resolve({ data: answers[url.replace('/api/v1/privacy', '').split('?')[0]] }))
  for (const m of [api.post, api.put, api.delete]) m.mockResolvedValue({ data: null })
})
afterEach(() => { cleanup(); vi.clearAllMocks() })
const show = () => { render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><PrivacyPage /></MemoryRouter></QueryClientProvider>); return userEvent.setup() }

describe('privacy and data', () => {
  it('shows every session, also an emergency, and what was opened', async () => {
    show()
    expect(await screen.findByText(/2 looks at 1 address/)).toBeTruthy(); expect(screen.getByText('Emergency')).toBeTruthy(); expect(screen.getByText(/agreed by thandi/)).toBeTruthy()
    expect(screen.getByText('/api/v1/crm/customers')).toBeTruthy()
  })
  it('ends an open session', async () => {
    const u = show(); await u.click(await screen.findByRole('button', { name: 'End this session' }))
    expect(api.post).toHaveBeenCalledWith('/api/v1/privacy/support-access/a/end')
  })
  it('lets support see one kind for a chosen time', async () => {
    const u = show(); await u.click((await screen.findAllByRole('button', { name: 'Allow for a while' }))[0])
    await u.selectOptions(screen.getByLabelText('For how long'), '24'); await u.click(screen.getByRole('button', { name: 'Allow it' }))
    expect(api.put).toHaveBeenCalledWith('/api/v1/privacy/support-visibility/HEALTH', { hours: 24 })
  })
  it('shows provider, country and purpose before AI is switched on, and wants a tick', async () => {
    const u = show(); await u.click(await screen.findByRole('button', { name: 'Switch on Lab results' }))
    const d = within(screen.getByRole('alertdialog')); for (const t of ['Anthropic', 'United States', 'Explains a result', 'The values']) expect(d.getByText(t)).toBeTruthy()
    await u.click(d.getByRole('button', { name: 'Switch on' })); expect(api.put).not.toHaveBeenCalled(); expect(d.getByText('Tick this to go on.')).toBeTruthy()
    await u.click(d.getByRole('checkbox')); await u.click(d.getByRole('button', { name: 'Switch on' }))
    expect(api.put).toHaveBeenCalledWith('/api/v1/privacy/ai/CLINIC_LAB', { on: true })
  })
  it('asks for a closing with the name of the company', async () => {
    const u = show(); await u.click(await screen.findByRole('button', { name: 'Close our company' }))
    await u.type(screen.getByLabelText('Type the name of your company'), 'Nkosi'); await u.click(screen.getByRole('button', { name: 'Ask to close it' }))
    expect(api.post).toHaveBeenCalledWith('/api/v1/privacy/closure', { companyName: 'Nkosi', reason: '' })
  })
  it('names the day, and the closing can be stopped', async () => {
    answers['/closure'] = { state: 'WAITING', askedBy: 'A', askedAt: '2026-12-27T08:00:00Z', reason: null, confirmedBy: 'B', closesAt: '2027-01-26T08:00:00Z', cancelledBy: null, cancelledAt: null, onlyOwner: false, youMayConfirm: false }
    const u = show(); expect(await screen.findByText('26 January 2027')).toBeTruthy()
    await u.click(screen.getByRole('button', { name: 'Keep our company open' })); expect(api.delete).toHaveBeenCalledWith('/api/v1/privacy/closure')
  })
  it('an auditor reads the log and changes nothing', async () => {
    rights = ['AUDIT_READ']; show(); await screen.findByText(/2 looks/)
    expect(screen.queryByRole('button', { name: /End this|Allow for|Switch on|Close our|Make a new/ })).toBeNull(); expect(api.get).not.toHaveBeenCalledWith('/api/v1/privacy/exports')
  })
  it('anybody else sees nothing', () => { rights = []; show(); expect(api.get).not.toHaveBeenCalled() })
})
