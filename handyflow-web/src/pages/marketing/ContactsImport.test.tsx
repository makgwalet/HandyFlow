// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import ContactsTab from './ContactsTab'
import { apiClient } from '../../api/client'

vi.mock('../../api/client', () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const post = vi.mocked(apiClient.post)

const CSV = 'email,name,emailOptedIn\nthabo@example.com,Thabo,true\nnew@example.com,New,true\nnot an address,X,true'

describe('Importing contacts', () => {
  beforeEach(() => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: {} } })
    post.mockResolvedValue({ data: { data: { rows: 3, imported: 1, leftOut: [{ email: 'thabo@example.com', reason: 'UNSUBSCRIBED' }, { email: 'not an address', reason: 'INVALID' }] } } })
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ContactsTab /></QueryClientProvider>)
    fireEvent.click(screen.getByRole('button', { name: 'Import CSV' }))
  })
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it('sends every row, the name of the file and the declaration as it was ticked, and shows who was left out and why', async () => {
    fireEvent.change(screen.getByLabelText('Choose a file'), { target: { files: [new File([CSV], 'June list.csv', { type: 'text/csv' })] } })
    const go = await screen.findByRole('button', { name: 'Import 2 contacts' })
    expect((go as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByRole('checkbox'))
    fireEvent.click(go)

    expect(await screen.findByText(/contact imported from 3 rows/)).toBeTruthy()
    const body = post.mock.calls[0][1] as { contacts: unknown[]; fileName: string; declaration: string }
    expect(body.contacts).toHaveLength(3)
    expect(body.fileName).toBe('June list.csv')
    expect(body.declaration).toMatch(/^POPIA declaration: I confirm that each of the 2 contacts marked as opted in has given explicit consent/)
    expect(screen.getByText('thabo@example.com')).toBeTruthy()
    expect(screen.getByText(/Unsubscribed\. They can come back/)).toBeTruthy()
    expect(screen.getByText(/Not a valid email address/)).toBeTruthy()
  })

  it('asks for no declaration, and sends none, when nobody is opted in', async () => {
    fireEvent.change(screen.getByLabelText('Or paste CSV data'), { target: { value: 'new@example.com,New,false' } })
    fireEvent.click(screen.getByRole('button', { name: 'Import 1 contacts' }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][1]).toMatchObject({ fileName: null, declaration: null })
  })
})
