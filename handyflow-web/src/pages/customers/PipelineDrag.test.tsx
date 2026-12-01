import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import PipelineBoard from './PipelineBoard'
import { dropResult, type PipelineLead } from './pipeline.logic'

const get = vi.fn(), patch = vi.fn()
let perms = new Set<string>()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), patch: (...a: unknown[]) => patch(...a), post: vi.fn() } }))
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.has(p) }))
vi.mock('../../store/auth.store', () => ({ useAuthStore: (sel: (s: { user: { userId: string } }) => unknown) => sel({ user: { userId: 'me' } }) }))
const lead = (id: string, name: string, o: Partial<PipelineLead> = {}): PipelineLead => ({ id, name, email: null, phone: null, ownerId: null, dealValue: null, expectedCloseDate: null, pipelineStage: 'NEW', ...o })
const leads = [lead('b', 'Bravo Foods'), lead('c', 'Cape Wines', { pipelineStage: 'WON' }), lead('k', 'Kilo Corp', { pipelineStage: 'WON', customerType: 'CUSTOMER' })]
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PipelineBoard /></QueryClientProvider>)
const dt = () => ({ dataTransfer: { setData: () => {}, effectAllowed: '' } })
beforeEach(() => { perms = new Set(['CUSTOMER_READ', 'CUSTOMER_UPDATE']); get.mockReset(); patch.mockReset(); patch.mockResolvedValue({ data: {} }); get.mockImplementation(() => Promise.resolve({ data: { data: leads } })) })
afterEach(cleanup)

describe('drop rule', () => {
  it('moves, asks why for lost, ignores the same column, refuses the rest', () => {
    expect(dropResult(leads[0], 'CONTACTED')).toEqual({ kind: 'move', stage: 'CONTACTED' })
    expect(dropResult(leads[0], 'WON')).toEqual({ kind: 'move', stage: 'WON' })
    expect(dropResult(leads[0], 'LOST')).toEqual({ kind: 'lost' })
    expect(dropResult(leads[0], 'NEW')).toEqual({ kind: 'same' })
    const refused = dropResult(leads[1], 'LOST')
    expect(refused.kind).toBe('refused')
    expect(dropResult(leads[2], 'NEW').kind).toBe('refused')
  })
})

describe('drag and drop on the board', () => {
  it('dropping a card on another column moves the lead', async () => {
    wrap()
    const card = await screen.findByLabelText('Bravo Foods')
    expect(card.getAttribute('draggable')).toBe('true')
    fireEvent.dragStart(card, dt())
    const col = screen.getByLabelText('Contacted column')
    fireEvent.dragOver(col, dt())
    fireEvent.drop(col, dt())
    await waitFor(() => expect(patch).toHaveBeenCalledWith('/api/v1/crm/customers/b/stage', { stage: 'CONTACTED' }))
  })

  it('dropping on Lost asks why instead of moving', async () => {
    wrap()
    fireEvent.dragStart(await screen.findByLabelText('Bravo Foods'), dt())
    fireEvent.drop(screen.getByLabelText('Lost column'), dt())
    expect(await screen.findByLabelText('Mark Bravo Foods lost')).toBeTruthy()
    expect(patch).not.toHaveBeenCalled()
  })

  it('a refused drop says why and changes nothing', async () => {
    wrap()
    fireEvent.dragStart(await screen.findByLabelText('Cape Wines'), dt())
    fireEvent.drop(screen.getByLabelText('Lost column'), dt())
    expect((await screen.findByRole('alert')).textContent).toContain('cannot go straight to lost')
    expect(patch).not.toHaveBeenCalled()
  })

  it('converted customers and people who cannot edit cannot drag', async () => {
    wrap()
    expect((await screen.findByLabelText('Kilo Corp')).getAttribute('draggable')).toBe('false')
    cleanup(); perms = new Set(['CUSTOMER_READ']); wrap()
    expect((await screen.findByLabelText('Bravo Foods')).getAttribute('draggable')).toBe('false')
    fireEvent.dragStart(screen.getByLabelText('Bravo Foods'), dt())
    fireEvent.drop(within(document.body).getByLabelText('Contacted column'), dt())
    expect(patch).not.toHaveBeenCalled()
  })
})
