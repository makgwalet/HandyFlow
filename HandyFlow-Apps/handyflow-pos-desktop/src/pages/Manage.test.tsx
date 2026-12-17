import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('../api/pos', () => ({ summary: vi.fn(), recentShifts: vi.fn(), zReport: vi.fn(), stockList: vi.fn(), salesBy: vi.fn(), offlineSettings: vi.fn() }))
import * as api from '../api/pos'
import { Manage } from './Manage'
import { useSession } from '../store/session'
const m = api as unknown as Record<string, ReturnType<typeof vi.fn>>

beforeEach(() => { cleanup(); Object.values(m).forEach((f) => f.mockReset()) })
afterEach(cleanup)

describe('Manage', () => {
  it('shows the day figures', async () => {
    m.summary.mockResolvedValue({ salesToday: 1234.5, salesThisMonth: 9000, transactionsToday: 12, transactionsThisMonth: 90, totalStockItems: 40, lowStockItems: 3, pendingOrders: 1 })
    render(<Manage online />)
    expect(await screen.findByText('R 1 234.50')).toBeTruthy()
    expect(screen.getByText('Below reorder level').nextSibling?.textContent).toBe('3')
  })

  it('shows a Z-report for the chosen shift, with the cash difference', async () => {
    m.summary.mockResolvedValue({})
    m.recentShifts.mockResolvedValue([{ id: 's1', sessionNumber: 'S-7', status: 'CLOSED', openedAt: '2026-12-16T06:00:00Z' }])
    m.zReport.mockResolvedValue({ sessionNumber: 'S-7', closedAt: '2026-12-16T16:00:00Z', grossSales: 100, totalVat: 15, totalDiscount: 0, netSales: 115, transactionCount: 3, refundCount: 0, totalRefunds: 0,
      openingFloat: 500, expectedCash: 615, closingFloat: 610, cashVariance: -5, byPaymentMethod: [{ paymentMethod: 'CASH', count: 3, totalAmount: 115 }], topItems: [] })
    render(<Manage online />)
    fireEvent.click(screen.getByRole('tab', { name: 'Z-report' }))
    await waitFor(() => expect(screen.getByRole('option', { name: /S-7/ })).toBeTruthy())
    fireEvent.change(screen.getByLabelText('Shift'), { target: { value: 's1' } })
    expect(await screen.findByLabelText('Z-report figures')).toBeTruthy()
    expect(screen.getByText('Cash difference').parentElement?.textContent).toMatch(/-R 5.00/)
  })

  it('lists stock, finds by text and marks what is short', async () => {
    m.stockList.mockResolvedValue([
      { id: '1', itemName: 'Mug', sku: 'MG', qtyOnHand: 2, reorderLevel: 10, sellingPrice: 50 },
      { id: '2', itemName: 'Tea', qtyOnHand: 40, reorderLevel: 5, sellingPrice: 30 },
    ])
    render(<Manage online />)
    fireEvent.click(screen.getByRole('tab', { name: 'Stock' }))
    expect(await screen.findByText(/short 8/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText('Find stock'), { target: { value: 'tea' } })
    expect(screen.queryByText(/^Mug/)).toBeNull()
    expect(screen.getByText('Tea')).toBeTruthy()
  })

  it('refuses a backwards date range without calling the server, then shows the report', async () => {
    m.summary.mockResolvedValue({})
    m.salesBy.mockResolvedValue({ groupBy: 'TILL', from: 'a', to: 'b', groups: [{ key: 't', label: 'Till 1', salesCount: 2, salesTotal: 200, refundCount: 0, refundTotal: 0, netTotal: 200, netVat: 26 }],
      totals: { key: '', label: '', salesCount: 2, salesTotal: 200, refundCount: 0, refundTotal: 0, netTotal: 200, netVat: 26 } })
    render(<Manage online />)
    fireEvent.click(screen.getByRole('tab', { name: 'Sales by' }))
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2999-01-01' } })
    fireEvent.click(screen.getByRole('button', { name: 'Show report' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/before/)
    expect(m.salesBy).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-12-01' } })
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-12-17' } })
    fireEvent.click(screen.getByRole('button', { name: 'Show report' }))
    expect(await screen.findByText('Till 1')).toBeTruthy()
  })

  it('says it needs the connection when offline and asks the server for nothing', async () => {
    render(<Manage online={false} />)
    expect(screen.getByText(/Offline\. These screens need the connection/)).toBeTruthy()
    expect(m.summary).not.toHaveBeenCalled()
  })

  it('has an Offline view for the limits, tills and held sales', async () => {
    m.summary.mockResolvedValue({}); m.offlineSettings.mockResolvedValue({ enabled: false, ready: false, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, priceTolerancePct: null, maxClockSkewMinutes: null })
    useSession.getState().signIn({ userId: 'u', email: 'a@b.c', name: 'Ann', permissions: ['POS_READ'] }, 't')
    render(<Manage online />)
    fireEvent.click(screen.getByRole('tab', { name: 'Offline' }))
    expect(await screen.findByRole('region', { name: 'Offline limits' })).toBeTruthy()
  })
})
