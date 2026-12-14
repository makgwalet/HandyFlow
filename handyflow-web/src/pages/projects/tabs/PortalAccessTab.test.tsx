// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { PortalAccessTab } from './PortalAccessTab'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const P = '/api/v1/projects/p1/portal'
const soon = () => new Date(Date.now() + 5 * 86400000).toISOString()
const status = (o: Record<string, unknown> = {}) => ({ enabled: true, accessible: true, expiresAt: soon(), token: 'tok1', ...o })

function mount(s = status()) {
  api.get.mockResolvedValue({ data: s })
  api.post.mockResolvedValue({ data: { ...s, token: 'newtok' } })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PortalAccessTab projectId="p1" clientName="Tshwane Logistics" currentToken="tok1" /></QueryClientProvider>)
}

describe('PortalAccessTab', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ']) })
  afterEach(() => cleanup())

  it('says the link works and warns when it is close to expiring', async () => {
    mount()
    expect(await screen.findByText('Link works')).toBeTruthy()
    expect(screen.getByText(/Read-only link for Tshwane Logistics/)).toBeTruthy()
    expect(screen.getByText(/5 days left/)).toBeTruthy()
  })

  it('says so when the link has expired and tells what to do', async () => {
    mount(status({ accessible: false, expiresAt: '2026-11-01T00:00:00Z' }))
    expect(await screen.findByText('Link expired')).toBeTruthy()
    expect(screen.getByText(/Issue a new link to give the client access again/)).toBeTruthy()
  })

  it('gives a non-administrator no controls', async () => {
    mount()
    await screen.findByText('Link works')
    expect(screen.queryByRole('button', { name: /Issue a new link/ })).toBeNull()
    expect(screen.queryByRole('button', { name: /Switch off/ })).toBeNull()
    expect(screen.getByText('Only a project administrator can change portal access.')).toBeTruthy()
  })

  it('asks before switching access off', async () => {
    perms.have = new Set(['PM_READ', 'PM_ADMIN'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: /Switch off/ }))
    expect(await screen.findByText('Switch the client portal off?')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    const buttons = screen.getAllByRole('button', { name: 'Switch off' })
    fireEvent.click(buttons[0])   // the confirm dialog is drawn before the page buttons
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${P}/revoke`))
  })

  it('offers Switch on when access is off', async () => {
    perms.have = new Set(['PM_READ', 'PM_ADMIN'])
    mount(status({ enabled: false, accessible: false }))
    expect(await screen.findByRole('button', { name: /Switch on/ })).toBeTruthy()
    expect(screen.queryByRole('button', { name: /Switch off/ })).toBeNull()
  })

  it('refuses a custom link period outside 1 to 730 days, and shows the new link once it is issued', async () => {
    perms.have = new Set(['PM_READ', 'PM_ADMIN'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: /Issue a new link/ }))
    fireEvent.change(screen.getByRole('combobox'), { target: { value: 'custom' } })
    fireEvent.change(screen.getByRole('spinbutton'), { target: { value: '900' } })
    fireEvent.click(screen.getByRole('button', { name: 'Issue link' }))
    expect(await screen.findByText('Choose between 1 and 730 days')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByRole('spinbutton'), { target: { value: '90' } })
    fireEvent.click(screen.getByRole('button', { name: 'Issue link' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${P}/rotate-token`, { ttlDays: 90 }))
    expect(((await screen.findByLabelText('Portal link')) as HTMLInputElement).value).toContain('/projects/portal/newtok')
  })
})
