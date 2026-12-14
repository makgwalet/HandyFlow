// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ScheduleSection } from './ScheduleSection'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), delete: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const P = '/api/v1/projects/p1'
type Row = Record<string, unknown>
const report = (o: Row = {}) => ({ dataDate: '2026-12-12', plannedStart: '2026-01-05', plannedFinish: '2026-12-18', baselineFinish: '2026-12-10', forecastFinish: '2026-12-18',
  finishVarianceDays: 6, cycleDetected: false, criticalTaskCount: 4, tasks: [], violations: [], unscheduledTaskIds: [], phases: [], ...o })
const dep = { id: 'd1', predecessorId: 't1', predecessorNumber: 'T-001', successorId: 't2', successorNumber: 'T-002', type: 'FS', lagDays: 2 }

function mount(r: Row = report(), deps: Row[] = [dep]) {
  api.get.mockImplementation(async (url: string) => (url === `${P}/schedule` ? { data: r } : url === `${P}/dependencies` ? { data: deps } : { data: [] }))
  api.post.mockResolvedValue({ data: {} })
  api.delete.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ScheduleSection projectId="p1" /></QueryClientProvider>)
}

describe('ScheduleSection', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ']) })
  afterEach(() => cleanup())

  it('shows the forecast against the baseline', async () => {
    mount()
    expect(await screen.findByText('6 d late')).toBeTruthy()
    expect(screen.getByText('Forecast finish')).toBeTruthy()
    expect(screen.getByText('Task links (1)')).toBeTruthy()
    expect(screen.getByText('Finish → start')).toBeTruthy()
    expect(screen.getByText('2 working days')).toBeTruthy()
  })

  it('says no forecast is possible when the links form a loop', async () => {
    mount(report({ cycleDetected: true }))
    expect(await screen.findByText('Unavailable')).toBeTruthy()
    expect(screen.getByText(/links form a loop/)).toBeTruthy()
  })

  it('lists the links the dates break', async () => {
    mount(report({ violations: [{ dependencyId: 'd1', predecessorNumber: 'T-001', successorNumber: 'T-002', type: 'FS', lagDays: 0, shortfallWorkingDays: 3, message: 'starts 3 working days too early' }] }))
    expect(await screen.findByText('Links the planned dates break')).toBeTruthy()
    expect(screen.getByText(/starts 3 working days too early/)).toBeTruthy()
  })

  it('warns when a phase is forecast past its end date', async () => {
    mount(report({ phases: [{ phaseId: 'f1', name: 'Structure', taskCount: 5, completedCount: 2, forecastFinish: '2026-12-20', phaseEndDate: '2026-12-15', forecastAfterPhaseEnd: true }] }))
    expect(await screen.findByText(/is forecast to finish/)).toBeTruthy()
    expect(screen.getByText('Structure')).toBeTruthy()
  })

  it('gives a read-only person no Link, Recalculate or Remove buttons', async () => {
    mount()
    await screen.findByText('6 d late')
    expect(screen.queryByRole('button', { name: /Link tasks/ })).toBeNull()
    expect(screen.queryByRole('button', { name: /Recalculate/ })).toBeNull()
    expect(screen.queryByRole('button', { name: /Remove/ })).toBeNull()
  })

  it('lets a writer recalculate, and asks before removing a link', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    fireEvent.click(await screen.findByRole('button', { name: /Recalculate/ }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${P}/schedule/recalculate`))
    fireEvent.click(screen.getByRole('button', { name: /Remove/ }))
    expect(await screen.findByText('Remove this link?')).toBeTruthy()
    expect(api.delete).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Remove link' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith(`${P}/dependencies/d1`))
  })
})
