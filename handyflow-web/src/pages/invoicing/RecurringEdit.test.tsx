import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import RecurringEditDialog from './RecurringEditDialog'
import RecurringLinesEditor from './RecurringLinesEditor'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())

const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const schedule = (o: any = {}) => ({ id: 's1', title: 'Monthly site security', notes: null, customerId: 'c1', startDate: '2026-01-01T00:00:00Z', endDate: null,
  walkinClientName: null, walkinClientEmail: null, walkinClientPhone: null, ...o })

describe('RecurringEditDialog', () => {
  it('saves a new title and end date for a customer schedule', async () => {
    api.put.mockResolvedValue({ data: {} })
    const onDone = vi.fn(), onClose = vi.fn()
    wrap(<RecurringEditDialog schedule={schedule()} onClose={onClose} onDone={onDone} />)
    const d = screen.getByRole('dialog')
    fireEvent.change(within(d).getByLabelText('Title'), { target: { value: 'Monthly site security (2027)' } })
    fireEvent.change(within(d).getByLabelText('Stop after (optional)'), { target: { value: '2027-12-31' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1',
      { title: 'Monthly site security (2027)', notes: undefined, endDate: '2027-12-31T21:59:59.000Z', reviewBeforeIssue: false }))
    await waitFor(() => expect(onDone).toHaveBeenCalled())
    expect(onClose).toHaveBeenCalled()
  })

  it('asks for a walk-in client name and shows what the server refused', async () => {
    api.put.mockRejectedValue({ response: { data: { message: 'A cancelled schedule cannot be changed' } } })
    wrap(<RecurringEditDialog schedule={schedule({ customerId: null, walkinClientName: 'Sam' })} onClose={() => {}} onDone={() => {}} />)
    const d = screen.getByRole('dialog')
    fireEvent.change(within(d).getByLabelText('Client name'), { target: { value: '' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Save changes' }))
    expect((await within(d).findByText(/needs a name/i))).toBeTruthy()
    fireEvent.change(within(d).getByLabelText('Client name'), { target: { value: 'Sam' } })
    fireEvent.click(within(d).getByRole('button', { name: 'Save changes' }))
    expect(await within(d).findByText(/cancelled schedule cannot be changed/)).toBeTruthy()
  })
})

describe('RecurringLinesEditor', () => {
  const lines = [{ id: 'l1', description: 'Security', unit: 'month', quantity: 1, unitPrice: 4000, vatRate: 15, lineTotal: 4000 },
                 { id: 'l2', description: 'Alarm rental', unit: 'month', quantity: 1, unitPrice: 300, vatRate: 15, lineTotal: 300 }]

  it('changes a price, but only offers Save once something changed', async () => {
    api.put.mockResolvedValue({ data: {} })
    const onChanged = vi.fn()
    wrap(<RecurringLinesEditor scheduleId="s1" lines={lines as any} onChanged={onChanged} onClose={() => {}} />)
    const save = screen.getByRole('button', { name: 'Save line: Security' }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Price: Security'), { target: { value: '4200' } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1/line-items/l1',
      { description: 'Security', unit: 'month', quantity: 1, unitPrice: 4200 }))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
  })

  it('removes a line, and never the last one', async () => {
    api.delete.mockResolvedValue({ data: {} })
    wrap(<RecurringLinesEditor scheduleId="s1" lines={lines as any} onChanged={() => {}} onClose={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Remove line: Alarm rental' }))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1/line-items/l2'))
    cleanup()
    wrap(<RecurringLinesEditor scheduleId="s1" lines={[lines[0]] as any} onChanged={() => {}} onClose={() => {}} />)
    expect((screen.getByRole('button', { name: 'Remove line: Security' }) as HTMLButtonElement).disabled).toBe(true)
  })

  it('adds a line after checking it', async () => {
    api.post.mockResolvedValue({ data: {} })
    wrap(<RecurringLinesEditor scheduleId="s1" lines={lines as any} onChanged={() => {}} onClose={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Add line' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/description/i)
    fireEvent.change(screen.getByLabelText('New line description'), { target: { value: 'CCTV monitoring' } })
    fireEvent.change(screen.getByLabelText('New line price'), { target: { value: '650' } })
    fireEvent.click(screen.getByRole('button', { name: 'Add line' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1/line-items',
      { description: 'CCTV monitoring', unit: 'each', quantity: 1, unitPrice: 650 }))
  })
})

describe('review before issue', () => {
  it('is saved from the edit dialog, and shown as it is now', async () => {
    api.put.mockResolvedValue({ data: {} })
    wrap(<RecurringEditDialog schedule={schedule({ reviewBeforeIssue: false })} onClose={() => {}} onDone={() => {}} />)
    const d = screen.getByRole('dialog')
    const box = within(d).getByLabelText('Review each invoice before it is issued') as HTMLInputElement
    expect(box.checked).toBe(false)
    fireEvent.click(box)
    fireEvent.click(within(d).getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/recurring-schedules/s1', expect.objectContaining({ reviewBeforeIssue: true })))
  })
  it('is checked when the schedule already has it, and not offered for a variable-hours contract', () => {
    wrap(<RecurringEditDialog schedule={schedule({ reviewBeforeIssue: true })} onClose={() => {}} onDone={() => {}} />)
    expect((screen.getByLabelText('Review each invoice before it is issued') as HTMLInputElement).checked).toBe(true)
    cleanup()
    wrap(<RecurringEditDialog schedule={schedule({ variableHours: true })} onClose={() => {}} onDone={() => {}} />)
    expect(screen.queryByLabelText('Review each invoice before it is issued')).toBeNull()
  })
})
