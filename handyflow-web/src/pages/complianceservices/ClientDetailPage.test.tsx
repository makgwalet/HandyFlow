// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import ClientDetailPage from './ClientDetailPage'

const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
vi.mock('../../hooks/usePermission', () => ({ usePermissions: () => true, usePermission: () => true }))
vi.mock('./ClientProfileTab', () => ({ default: () => <div>ClientProfileTab shown</div> }))
vi.mock('./ClientPartiesTab', () => ({ default: () => <div>ClientPartiesTab shown</div> }))
vi.mock('./ClientObligationsTab', () => ({ default: () => <div>ClientObligationsTab shown</div> }))
vi.mock('./ClientCasesTab', () => ({ default: () => <div>ClientCasesTab shown</div> }))
vi.mock('./ClientQuotesTab', () => ({ default: () => <div>ClientQuotesTab shown</div> }))
vi.mock('./ClientAgreementsTab', () => ({ default: () => <div>ClientAgreementsTab shown</div> }))
vi.mock('./ClientPortalTab', () => ({ default: () => <div>ClientPortalTab shown</div> }))
vi.mock('./ClientRegulatoryTab', () => ({ default: () => <div>ClientRegulatoryTab shown</div> }))
vi.mock('./ClientQualityTab', () => ({ default: () => <div>ClientQualityTab shown</div> }))
vi.mock('./ClientRequestsTab', () => ({ default: () => <div>ClientRequestsTab shown</div> }))
vi.mock('./ClientTimeTab', () => ({ default: () => <div>ClientTimeTab shown</div> }))
vi.mock('./ClientProvidersTab', () => ({ default: () => <div>ClientProvidersTab shown</div> }))
vi.mock('./ClientSmsTab', () => ({ default: () => <div>ClientSmsTab shown</div> }))
vi.mock('./ClientAssessmentsTab', () => ({ default: () => <div>ClientAssessmentsTab shown</div> }))
vi.mock('./ClientRegistrationsTab', () => ({ default: () => <div>ClientRegistrationsTab shown</div> }))
vi.mock('./ClientDocumentsTab', () => ({ default: () => <div>ClientDocumentsTab shown</div> }))
vi.mock('./ClientDeadlinesTab', () => ({ default: () => <div>ClientDeadlinesTab shown</div> }))
vi.mock('./ClientTendersTab', () => ({ default: () => <div>ClientTendersTab shown</div> }))
vi.mock('./ClientRequirementsTab', () => ({ default: () => <div>ClientRequirementsTab shown</div> }))
vi.mock('./ClientOverviewTab', () => ({ default: () => <div>ClientOverviewTab shown</div> }))
vi.mock('./ClientCustomerLink', () => ({ default: () => <div>ClientCustomerLink shown</div> }))
vi.mock('./DownloadButton', () => ({ default: () => <div>DownloadButton shown</div> }))

const client = { id: 'c1', name: 'Mokoena Trading', crmCustomerId: 'k1', crmCustomerFound: true, crmCustomerName: 'Mokoena', contactEmail: null, contactPhone: null, mandateNotes: null, status: 'ACTIVE' }

function renderAt(path: string) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={[path]}><Routes><Route path="/complianceservices/clients/:clientId" element={<ClientDetailPage />} /></Routes></MemoryRouter></QueryClientProvider>)
}

describe('ClientDetailPage tab groups', () => {
  afterEach(cleanup)
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: client } }) })

  it('opens on the overview, with five groups and no second row of tabs', async () => {
    renderAt('/complianceservices/clients/c1')
    expect(await screen.findByText('ClientOverviewTab shown')).toBeTruthy()
    for (const g of ['Overview', 'Compliance', 'Work', 'Billing', 'Client']) expect(screen.getByRole('button', { name: g })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Deadlines' })).toBeNull()
  })

  it('choosing a group shows its tabs and opens the first one, deadlines for Compliance', async () => {
    renderAt('/complianceservices/clients/c1')
    await screen.findByText('ClientOverviewTab shown')
    fireEvent.click(screen.getByRole('button', { name: 'Compliance' }))
    expect(screen.getByText('ClientDeadlinesTab shown')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Obligations' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Obligations' }))
    expect(screen.getByText('ClientObligationsTab shown')).toBeTruthy()
  })

  it('a link with ?tab= opens that tab inside its group', async () => {
    renderAt('/complianceservices/clients/c1?tab=requirements')
    expect(await screen.findByText('ClientRequirementsTab shown')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Compliance' }).getAttribute('aria-pressed')).toBe('true')
  })

  it('an unknown ?tab= falls back to the overview', async () => {
    renderAt('/complianceservices/clients/c1?tab=nonsense')
    expect(await screen.findByText('ClientOverviewTab shown')).toBeTruthy()
  })

  it('a client with no CRM customer shows the link card', async () => {
    get.mockResolvedValue({ data: { data: { ...client, crmCustomerId: null, crmCustomerFound: false, crmCustomerName: null } } })
    renderAt('/complianceservices/clients/c1')
    expect(await screen.findByText('ClientCustomerLink shown')).toBeTruthy()
  })
})
