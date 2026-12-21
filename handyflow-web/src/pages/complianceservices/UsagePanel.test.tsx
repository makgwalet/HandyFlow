// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import UsagePanel from './UsagePanel'

const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))

const today = { date: '2027-03-10', activeClients: 48, staffUsers: 6, portalUsers: 21, activeAgreements: 30, smsMonth: 120, quotesMonth: 4 }
const month = (m: string, clients: number) => ({ month: m, days: 28, peakActiveClients: clients, peakStaffUsers: 6, peakPortalUsers: 20, peakActiveAgreements: 29, smsSent: 300, quotes: 5 })

function renderIt() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><UsagePanel /></QueryClientProvider>)
}

describe('UsagePanel', () => {
  afterEach(cleanup)
  beforeEach(() => { get.mockReset() })

  it('shows today as tiles and the months newest first, with the change in clients', async () => {
    get.mockResolvedValue({ data: { data: { today, months: [month('2027-01', 40), month('2027-02', 45)] } } })
    renderIt()
    expect(await screen.findByText('Text messages this month')).toBeTruthy()
    expect(screen.getByText('120')).toBeTruthy()
    const rows = screen.getAllByRole('row').map(r => r.textContent ?? '')
    expect(rows[1]).toContain('February 2027')
    expect(rows[1]).toContain('up 5')
    expect(rows[2]).toContain('January 2027')
    expect(screen.getByText(/Nothing is limited or blocked/)).toBeTruthy()
  })

  it('says so when there is no history yet', async () => {
    get.mockResolvedValue({ data: { data: { today, months: [] } } })
    renderIt()
    expect(await screen.findByText(/No history yet/)).toBeTruthy()
  })

  it('says what is needed when the person is not allowed to see it', async () => {
    get.mockRejectedValue({ response: { status: 403 } })
    renderIt()
    expect((await screen.findByRole('alert')).textContent).toMatch(/administrator permission/)
  })
})
