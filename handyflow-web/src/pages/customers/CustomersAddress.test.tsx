import { StrictMode } from 'react'
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom'
import { CustomersPage } from './CustomersPage'

const get = vi.fn()
vi.mock('../../hooks/usePermission', () => ({ usePermission: () => true, usePermissions: () => true }))
vi.mock('../../store/auth.store', () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: 'me', permissions: [] }, tenant: { id: 't' } }) }))
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() } }))

const row = { id: 'c1', name: 'Granite Field', customerType: 'LEAD', status: 'ACTIVE', email: 'a@b.co', tags: [], pipelineStage: 'NEW' }
const Where = () => { const go = useNavigate(); return <><p data-testid="where">{useLocation().search}</p><button type="button" onClick={() => go('?open=c1')}>The link again</button></> }
const show = (at: string) => render(<StrictMode><MemoryRouter initialEntries={[at]}><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CustomersPage /><Where /></QueryClientProvider></MemoryRouter></StrictMode>)
const settle = () => new Promise(r => setTimeout(r, 150))
const timeline = () => screen.queryByRole('dialog', { name: 'Activity timeline' })

beforeEach(() => {
  get.mockReset()
  get.mockImplementation(async (u: string) => u === '/api/v1/crm/customers/c1' ? { data: { data: row } }
    : u.startsWith('/api/v1/crm/customers?') || u.includes('/activit') ? { data: { data: { content: u.includes('/activit') ? [] : [row], totalElements: 1, totalPages: 1, number: 0 } } } : { data: { data: [] } })
})
afterEach(cleanup)

describe('the record in the address', () => {
  it('closes for good when it was opened by a link, and the same link opens it again', async () => {
    show('/customers/customers?open=c1')
    await screen.findByRole('dialog', { name: 'Activity timeline' })
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))
    await settle()
    expect(timeline()).toBeNull()
    expect(screen.getByTestId('where').textContent).toBe('')
    fireEvent.click(screen.getByText('The link again'))
    expect(await screen.findByRole('dialog', { name: 'Activity timeline' })).toBeTruthy()
  })

  it('closes for good when it was opened in the list, with the button and with Escape', async () => {
    show('/customers/customers')
    for (const close of [() => fireEvent.click(screen.getByRole('button', { name: 'Close' })), () => fireEvent.keyDown(window, { key: 'Escape' })]) {
      fireEvent.click(await screen.findByTitle('Activity timeline'))
      await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('?open=c1'))
      close()
      await settle()
      expect(timeline()).toBeNull()
      expect(screen.getByTestId('where').textContent).toBe('')
    }
  })
})
