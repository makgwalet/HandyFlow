import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { exportFileName, exportParams, lastMonth, rangeError } from './accountingExport.logic'
import AccountingExportSection from '../settings/AccountingExportSection'
import { apiClient } from '../../api/client'
import * as csv from './csv'

vi.mock('../../api/client')

describe('export logic', () => {
  it('checks the dates', () => {
    expect(rangeError('2026-11-01', '2026-11-30')).toBeNull()
    expect(rangeError('', '2026-11-30')).toBeTruthy()
    expect(rangeError('2026-11-30', '2026-11-01')).toBeTruthy()
    expect(rangeError('2025-01-01', '2026-11-30')).toBeTruthy()
  })
  it('finds last month', () => {
    expect(lastMonth(new Date(2026, 10, 19))).toEqual(['2026-10-01', '2026-10-31'])
    expect(lastMonth(new Date(2026, 0, 5))).toEqual(['2025-12-01', '2025-12-31'])
  })
  it('leaves empty coding fields out', () => {
    expect(exportParams({ format: 'xero', from: 'a', to: 'b', salesAccount: ' 400 ', taxStandard: '', taxZero: undefined })).toEqual({ format: 'xero', from: 'a', to: 'b', salesAccount: '400' })
    expect(exportFileName({ format: 'sage', from: '2026-10-01', to: '2026-10-31' })).toBe('invoices-sage-2026-10-01-to-2026-10-31.csv')
  })
})

describe('AccountingExportSection', () => {
  afterEach(cleanup)
  beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.restoreAllMocks() })
  it('downloads what the server sends', async () => {
    const save = vi.spyOn(csv, 'downloadCsv').mockImplementation(() => {})
    vi.mocked(apiClient.get).mockResolvedValue({ data: 'h1,h2\r\na,b\r\nc,d\r\n' })
    render(<AccountingExportSection />)
    fireEvent.click(screen.getByText('Download CSV'))
    await waitFor(() => expect(save).toHaveBeenCalled())
    expect(vi.mocked(apiClient.get).mock.calls[0][0]).toBe('/api/v1/invoicing/export/accounting')
    expect(await screen.findByText('Saved 2 invoice lines.')).toBeTruthy()
  })
  it('says so when there is nothing to export', async () => {
    const save = vi.spyOn(csv, 'downloadCsv').mockImplementation(() => {})
    vi.mocked(apiClient.get).mockResolvedValue({ data: 'h1,h2\r\n' })
    render(<AccountingExportSection />)
    fireEvent.click(screen.getByText('Download CSV'))
    expect(await screen.findByText('No issued invoices in those dates.')).toBeTruthy()
    expect(save).not.toHaveBeenCalled()
  })
  it('shows the server problem', async () => {
    vi.mocked(apiClient.get).mockRejectedValue({ response: { data: { message: 'Narrow the dates' } } })
    render(<AccountingExportSection />)
    fireEvent.click(screen.getByText('Download CSV'))
    expect((await screen.findByRole('alert')).textContent).toContain('Narrow the dates')
  })
  it('refuses bad dates without calling the server', () => {
    render(<AccountingExportSection />)
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '' } })
    fireEvent.click(screen.getByText('Download CSV'))
    expect(screen.getByRole('alert')).toBeTruthy()
    expect(apiClient.get).not.toHaveBeenCalled()
  })
})
