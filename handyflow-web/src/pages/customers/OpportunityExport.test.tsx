import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { OpportunityExport } from './OpportunityExport'
import { opportunityExportPlan } from './opportunityExport.logic'

const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
beforeEach(() => {
  get.mockReset(); get.mockResolvedValue({ data: new Blob(['x']), headers: { 'content-type': 'text/csv' } })
  URL.createObjectURL = vi.fn(() => 'blob:x'); URL.revokeObjectURL = vi.fn()
})
afterEach(cleanup)

describe('opportunityExportPlan', () => {
  it('names the file by what it holds and the local day', () => {
    const d = new Date(2026, 10, 5)
    expect(opportunityExportPlan(true, d)).toEqual({ url: '/api/v1/crm/opportunities/export/csv?openOnly=true', filename: 'opportunities-open-2026-11-05.csv' })
    expect(opportunityExportPlan(false, d).url).toBe('/api/v1/crm/opportunities/export/csv')
    expect(opportunityExportPlan(false, d).filename).toBe('opportunities-2026-11-05.csv')
  })
})

describe('OpportunityExport', () => {
  it('asks for the open deals only', async () => {
    render(<OpportunityExport />)
    fireEvent.click(screen.getByRole('button', { name: /Export open/ }))
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(get.mock.calls[0][0]).toBe('/api/v1/crm/opportunities/export/csv?openOnly=true')
  })
  it('asks for all of them', async () => {
    render(<OpportunityExport />)
    fireEvent.click(screen.getByRole('button', { name: /Export all/ }))
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(get.mock.calls[0][0]).toBe('/api/v1/crm/opportunities/export/csv')
  })
  it('shows the server\'s reason when the export fails', async () => {
    get.mockRejectedValue({ response: { data: { message: 'You do not have permission' } } })
    render(<OpportunityExport />)
    fireEvent.click(screen.getByRole('button', { name: /Export all/ }))
    await waitFor(() => expect(screen.getByRole('alert')).toBeTruthy())
  })
})
