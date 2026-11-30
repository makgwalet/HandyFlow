import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import EscalationPanel from './EscalationPanel'
import { plusYears, todaySA } from './escalation.logic'

afterEach(() => cleanup())
beforeEach(() => { vi.clearAllMocks(); api.get.mockResolvedValue({ data: { data: [] } }) })

const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const sched = (o: any = {}) => ({ id: 's1', status: 'ACTIVE', variableHours: false, total: 1150, lineItems: [{ description: 'Rental', quantity: 1, unitPrice: 1000, vatRate: 15, lineTotal: 1150 }], escalationPercent: null, nextEscalationOn: null, ...o })
const future = plusYears(todaySA(), 1)

describe('EscalationPanel', () => {
  it('says there is no increase and lets staff set one', async () => {
    api.put.mockResolvedValue({ data: {} })
    const onChanged = vi.fn()
    wrap(<EscalationPanel schedule={sched()} canEdit onChanged={onChanged} />)
    expect(screen.getByText(/No yearly increase/)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Set a yearly increase' }))
    fireEvent.change(screen.getByLabelText('Increase (%)'), { target: { value: '7.5' } })
    fireEvent.change(screen.getByLabelText('First increase on'), { target: { value: future } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1/escalation', { percent: 7.5, firstOn: future }))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
  })

  it('does not send a past date and says why', () => {
    wrap(<EscalationPanel schedule={sched()} canEdit onChanged={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Set a yearly increase' }))
    fireEvent.change(screen.getByLabelText('Increase (%)'), { target: { value: '7' } })
    fireEvent.change(screen.getByLabelText('First increase on'), { target: { value: '2020-01-01' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(screen.getByText(/future date/i)).toBeTruthy()
    expect(api.put).not.toHaveBeenCalled()
  })

  it('shows the plan and the new price, and turns it off', async () => {
    api.put.mockResolvedValue({ data: {} })
    wrap(<EscalationPanel schedule={sched({ escalationPercent: 7.5, nextEscalationOn: future })} canEdit onChanged={() => {}} />)
    expect(screen.getByText(/7.5%/)).toBeTruthy()
    expect(screen.getByText(/about R\s?1\s?236,25|about R 1[\s ,.]236[.,]25/)).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Turn off' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1/escalation', { percent: null, firstOn: null }))
  })

  it('lists increases already applied', async () => {
    api.get.mockResolvedValue({ data: { data: [{ appliedOn: '2026-03-01', percent: 6, totalBefore: 1000, totalAfter: 1060 }] } })
    wrap(<EscalationPanel schedule={sched()} canEdit onChanged={() => {}} />)
    expect(await screen.findByRole('table', { name: 'Increases applied' })).toBeTruthy()
    expect(screen.getByText('6%')).toBeTruthy()
  })

  it('shows the server refusal', async () => {
    api.put.mockRejectedValue({ response: { data: { message: 'A cancelled schedule cannot be changed' } } })
    wrap(<EscalationPanel schedule={sched()} canEdit onChanged={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Set a yearly increase' }))
    fireEvent.change(screen.getByLabelText('Increase (%)'), { target: { value: '7' } })
    fireEvent.change(screen.getByLabelText('First increase on'), { target: { value: future } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText(/cancelled schedule cannot be changed/)).toBeTruthy()
  })

  it('hides the buttons without permission, for finished schedules, and the whole panel for variable hours', () => {
    const { unmount } = wrap(<EscalationPanel schedule={sched()} canEdit={false} onChanged={() => {}} />)
    expect(screen.queryByRole('button', { name: 'Set a yearly increase' })).toBeNull(); unmount()
    const b = wrap(<EscalationPanel schedule={sched({ status: 'CANCELLED' })} canEdit onChanged={() => {}} />)
    expect(screen.queryByRole('button', { name: 'Set a yearly increase' })).toBeNull(); b.unmount()
    wrap(<EscalationPanel schedule={sched({ variableHours: true })} canEdit onChanged={() => {}} />)
    expect(screen.queryByLabelText('Yearly price increase')).toBeNull()
  })
})
