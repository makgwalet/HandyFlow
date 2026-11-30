import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))

import DocumentExtras from './DocumentExtras'
import CustomFieldsSection from '../settings/CustomFieldsSection'

afterEach(() => cleanup())
beforeEach(() => vi.clearAllMocks())
const one = (d: unknown) => ({ data: { data: d } })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const field = { id: 'f1', appliesTo: 'INVOICE', label: 'Cost centre', type: 'TEXT', required: true, print: true, sortOrder: 0, active: true }

describe('DocumentExtras', () => {
  beforeEach(() => {
    api.get.mockImplementation((url: string) => Promise.resolve(url.endsWith('/custom-values') ? one({ fields: [field], values: {} })
      : one([{ id: 'a1', fileName: 'order.pdf', contentType: 'application/pdf', sizeBytes: 2048, uploadedAt: '2026-11-30T08:00:00Z' }])))
  })
  it('saves a value, and refuses to save a required one empty', async () => {
    api.put.mockResolvedValue(one(null))
    wrap(<DocumentExtras kind="invoices" id="i1" canEdit />)
    await screen.findByLabelText('Cost centre')
    fireEvent.click(screen.getByText('Save details'))
    expect(await screen.findByText('Cost centre is required.')).toBeTruthy()
    expect(api.put).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('Cost centre'), { target: { value: '4410' } })
    fireEvent.click(screen.getByText('Save details'))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/api/v1/invoicing/invoices/i1/custom-values', { values: { f1: '4410' } }))
  })
  it('lists the files, and removes one', async () => {
    api.delete.mockResolvedValue(one(null))
    wrap(<DocumentExtras kind="quotes" id="q1" canEdit />)
    await screen.findByText('order.pdf')
    fireEvent.click(screen.getByLabelText('Remove order.pdf'))
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/api/v1/invoicing/quotes/q1/attachments/a1'))
  })
  it('refuses a file of the wrong kind without uploading', async () => {
    wrap(<DocumentExtras kind="invoices" id="i1" canEdit />)
    await screen.findByText('order.pdf')
    fireEvent.change(screen.getByLabelText('Attach a file'), { target: { files: [new File(['x'], 'run.exe')] } })
    expect(await screen.findByText(/Attach a PDF/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
  it('is read-only without edit rights', async () => {
    wrap(<DocumentExtras kind="invoices" id="i1" canEdit={false} />)
    await screen.findByText('order.pdf')
    expect((screen.getByLabelText('Cost centre') as HTMLInputElement).disabled).toBe(true)
    expect(screen.queryByText('Save details')).toBeNull()
  })
})

describe('CustomFieldsSection', () => {
  it('adds a field', async () => {
    api.get.mockResolvedValue(one([]))
    api.post.mockResolvedValue(one({}))
    wrap(<CustomFieldsSection />)
    fireEvent.change(screen.getByLabelText('New invoice field name'), { target: { value: 'Site code' } })
    fireEvent.change(screen.getByLabelText('New invoice field type'), { target: { value: 'NUMBER' } })
    fireEvent.click(screen.getAllByText('Add field')[0])
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/invoicing/custom-fields', { appliesTo: 'INVOICE', label: 'Site code', type: 'NUMBER', required: false, print: false }))
  })
  it('wants a name', async () => {
    api.get.mockResolvedValue(one([]))
    wrap(<CustomFieldsSection />)
    fireEvent.click(screen.getAllByText('Add field')[0])
    expect((await screen.findAllByRole('alert'))[0].textContent).toContain('needs a name')
    expect(api.post).not.toHaveBeenCalled()
  })
})
