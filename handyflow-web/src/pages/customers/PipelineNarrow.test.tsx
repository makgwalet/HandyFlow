import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import PipelineBoard from './PipelineBoard'
import { columns, visibleColumns, type PipelineLead } from './pipeline.logic'

const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), patch: vi.fn(), post: vi.fn() } }))
vi.mock('../../hooks/usePermission', () => ({ usePermission: () => true }))
vi.mock('../../store/auth.store', () => ({ useAuthStore: (sel: (s: { user: { userId: string } }) => unknown) => sel({ user: { userId: 'me' } }) }))
const lead = (id: string, name: string, stage: PipelineLead['pipelineStage']): PipelineLead => ({ id, name, email: null, phone: null, ownerId: null, dealValue: null, expectedCloseDate: null, pipelineStage: stage })
const leads = [lead('a', 'Acme', 'NEW'), lead('b', 'Bravo', 'QUALIFIED'), lead('c', 'Cape', 'QUALIFIED')]
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PipelineBoard /></QueryClientProvider>)
const setWidth = (narrow: boolean) => {
  window.matchMedia = ((q: string) => ({ matches: narrow, media: q, addEventListener: () => {}, removeEventListener: () => {}, addListener: () => {}, removeListener: () => {}, onchange: null, dispatchEvent: () => false })) as unknown as typeof window.matchMedia
}
beforeEach(() => { get.mockReset(); get.mockImplementation(() => Promise.resolve({ data: { data: leads } })) })
afterEach(() => { cleanup(); // @ts-expect-error remove the stub so other tests see no matchMedia
  delete window.matchMedia })

describe('visibleColumns', () => {
  it('keeps all columns when wide, only the chosen one when narrow', () => {
    const cols = columns(leads)
    expect(visibleColumns(cols, false, 'NEW').length).toBe(5)
    expect(visibleColumns(cols, true, 'QUALIFIED').map(c => c.stage)).toEqual(['QUALIFIED'])
  })
})

describe('board on a phone', () => {
  it('shows stage tabs with counts and one column at a time', async () => {
    setWidth(true); wrap()
    const tabs = await screen.findByRole('tablist', { name: 'Pipeline stages' })
    expect(tabs.textContent).toContain('New (1)')
    expect(tabs.textContent).toContain('Qualified (2)')
    expect(screen.getByLabelText('New column')).toBeTruthy()
    expect(screen.queryByLabelText('Qualified column')).toBeNull()
    fireEvent.click(screen.getByRole('tab', { name: 'Qualified (2)' }))
    expect(screen.getByLabelText('Qualified column')).toBeTruthy()
    expect(screen.queryByLabelText('New column')).toBeNull()
    expect(screen.getByRole('tab', { name: 'Qualified (2)' }).getAttribute('aria-selected')).toBe('true')
  })

  it('stays the five-column board on a wide screen', async () => {
    setWidth(false); wrap()
    await screen.findByLabelText('New column')
    expect(screen.queryByRole('tablist')).toBeNull()
    expect(screen.getByLabelText('Lost column')).toBeTruthy()
  })
})
