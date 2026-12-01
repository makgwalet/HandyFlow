import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { ExportButton } from './ExportButton'
import { exportParams, NO_FILTERS } from './filters.logic'

const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
beforeEach(() => {
  get.mockReset(); get.mockResolvedValue({ data: new Blob(['x']), headers: { 'content-type': 'text/csv' } })
  URL.createObjectURL = vi.fn(() => 'blob:x'); URL.revokeObjectURL = vi.fn()
})
afterEach(cleanup)

describe('export follows the list', () => {
  it('builds the same parameters as the list', () => {
    expect(exportParams('', NO_FILTERS).toString()).toBe('')
    expect(Object.fromEntries(exportParams(' acme ', { ...NO_FILTERS, type: 'LEAD', tag: 'vip' }))).toEqual({ search: 'acme', type: 'LEAD', tag: 'vip' })
  })

  it('offers only the full export when nothing narrows the list', () => {
    render(<ExportButton narrowing={exportParams('', NO_FILTERS)} />)
    fireEvent.click(screen.getByRole('button', { name: /Export/ }))
    expect(screen.queryByText('What the list shows (CSV)')).toBeNull()
    expect(screen.getByText('Active customers (CSV)')).toBeTruthy()
  })

  it('offers what the list shows when it is narrowed, and sends the parameters', async () => {
    render(<ExportButton narrowing={exportParams('acme', { ...NO_FILTERS, status: 'ACTIVE' })} />)
    fireEvent.click(screen.getByRole('button', { name: /Export/ }))
    fireEvent.click(screen.getByText('What the list shows (CSV)'))
    await waitFor(() => expect(get).toHaveBeenCalledWith('/api/v1/crm/customers/export/csv?search=acme&status=ACTIVE', { responseType: 'blob' }))
  })
})
