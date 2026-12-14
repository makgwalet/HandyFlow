// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { SafetyTab } from './SafetyTab'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

type Row = Record<string, unknown>
const incident = (o: Row = {}) => ({ id: 'i1', label: 'INC-001', incidentType: 'LOST_TIME', occurredOn: '2026-12-01', occurredTime: null, location: 'Block A', description: 'Fell from a ladder',
  injuredName: 'Sipho', injuredCompany: null, immediateAction: null, daysLost: 3, reportable: true, reportedOn: null, reportReference: null, rootCause: null, status: 'OPEN', closedByName: null,
  actions: [{ id: 'a1', description: 'Replace ladder', assignedToName: null, dueDate: null, doneOn: null }], openActions: 1, ...o })
const overview = (incidents: Row[] = [incident()]) => ({
  summary: { incidents: incidents.length, open: incidents.length, nearMisses: 0, lostTime: 1, totalDaysLost: 3, reportableNotReported: 1, daysSinceLostTime: 11, talksLast30Days: 0, openActions: 1 },
  incidents, talks: [] })
const permits = { summary: { activePermits: 0, expiredPermits: 0, inductedPeople: 0, inductionsExpiring: 0, inductionsExpired: 0 }, permits: [], inductions: [] }

function mount() {
  api.get.mockImplementation(async (url: string) => ({ data: url.endsWith('/permits-overview') ? permits : overview() }))
  api.post.mockResolvedValue({ data: incident() })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SafetyTab projectId="p1" /></QueryClientProvider>)
}

describe('SafetyTab', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ']) })
  afterEach(() => cleanup())

  it('shows the headline figures and the incident list', async () => {
    mount()
    expect(await screen.findByText('INC-001')).toBeTruthy()
    expect(screen.getByText('Days since lost-time injury')).toBeTruthy()
    expect(screen.getByText('11')).toBeTruthy()
    expect(screen.getByText('Not reported')).toBeTruthy()
    expect(screen.getByText('0/1 done')).toBeTruthy()
  })

  it('hides recording and closing from a read-only person', async () => {
    mount()
    await screen.findByText('INC-001')
    expect(screen.queryByText('Record incident')).toBeNull()
    fireEvent.click(screen.getByText('INC-001'))
    expect(screen.queryByText('Close incident')).toBeNull()
    expect(screen.queryByText('Start investigation')).toBeNull()
  })

  it('lets a manager close an incident only after confirming', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE', 'PM_APPROVE'])
    mount()
    fireEvent.click(await screen.findByText('INC-001'))
    fireEvent.click(await screen.findByRole('button', { name: 'Close incident' }))
    expect(api.post).not.toHaveBeenCalled()
    await screen.findByText(/It can no longer be changed/)
    const buttons = screen.getAllByRole('button', { name: 'Close incident' })
    fireEvent.click(buttons[buttons.length - 1])   // the confirm dialog's button is the last one in the page
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/projects/p1/safety/incidents/i1/close'))
  })

  it('refuses an incident with no description and sends a valid one', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByText('Record incident'))
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Describe what happened')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('What happened'), { target: { value: 'Cable across walkway' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    const [url, body] = api.post.mock.calls[0]
    expect(url).toBe('/api/v1/projects/p1/safety/incidents')
    expect(body).toMatchObject({ incidentType: 'NEAR_MISS', description: 'Cable across walkway', daysLost: 0, reportable: false })
  })

  it('asks for the injured person on an injury type', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByText('Record incident'))
    fireEvent.change(screen.getByLabelText('Incident type'), { target: { value: 'LOST_TIME' } })
    fireEvent.change(screen.getByLabelText('What happened'), { target: { value: 'Fell' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Name the injured person')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
})
