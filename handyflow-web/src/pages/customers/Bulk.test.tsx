import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { readFileSync } from 'node:fs'
import { BulkBar } from './BulkBar'
import { allText, chunk, mergeResults, offerText, selectAllOffer, deleteConfirmText, deleteMessage, bulkBody, bulkProblem, campaignChoices, campaignLabel, confirmText, needsConfirm, pageState, resultMessage, toggleId, togglePage } from './bulk.logic'

const get = vi.fn(), post = vi.fn()
let perms = new Set<string>()
vi.mock('../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.has(p) }))
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
beforeEach(() => {
  perms = new Set(['CUSTOMER_UPDATE'])
  get.mockReset(); post.mockReset()
  get.mockResolvedValue({ data: { data: { content: [{ id: 'u1', firstName: 'Thandi', lastName: 'Zulu' }] } } })
  post.mockResolvedValue({ data: { data: { done: 2, failed: 0, failures: [] } } })
})
afterEach(cleanup)

describe('bulk logic', () => {
  it('toggles one and the page', () => {
    const s = toggleId(new Set(), 'a')
    expect([...s]).toEqual(['a'])
    expect([...toggleId(s, 'a')]).toEqual([])
    expect(pageState(new Set(['a']), ['a', 'b'])).toBe('some')
    expect([...togglePage(new Set(['a']), ['a', 'b'])].sort()).toEqual(['a', 'b'])
    expect([...togglePage(new Set(['a', 'b', 'z']), ['a', 'b'])]).toEqual(['z'])
    expect(pageState(new Set(), [])).toBe('none')
  })
  it('says what is missing', () => {
    expect(bulkProblem('ADD_TAG', 0, 'vip', false)).toBe('Pick at least one customer')
    expect(bulkProblem('ADD_TAG', 2001, 'vip', false)).toBe('Pick at most 2000 at a time')
    expect(bulkProblem('ADD_TAG', 2000, 'vip', false)).toBeNull()
    expect(bulkProblem('ADD_TAG', 2, ' ', false)).toBe('Choose a tag')
    expect(bulkProblem('ASSIGN_OWNER', 2, '', false)).toBe('Choose an owner, or "Nobody"')
    expect(bulkProblem('ASSIGN_OWNER', 2, '', true)).toBeNull()
  })
  it('builds the request', () => {
    expect(bulkBody('ADD_TAG', new Set(['a']), ' vip ', '')).toEqual({ ids: ['a'], action: 'ADD_TAG', tag: 'vip', ownerId: null, status: null, stage: null, lostReason: null, lostNote: null })
    expect(bulkBody('SET_STATUS', new Set(['a']), 'x', 'u1', 'BLOCKED')).toEqual({ ids: ['a'], action: 'SET_STATUS', tag: null, ownerId: null, status: 'BLOCKED', stage: null, lostReason: null, lostNote: null })
    expect(bulkProblem('SET_STATUS', 1, '', false, '', '')).toBe('Choose a status')
    expect(bulkProblem('SET_STATUS', 1, '', false, '', 'ACTIVE')).toBeNull()
    expect(bulkBody('ASSIGN_OWNER', new Set(['a']), 'x', 'u1')).toEqual({ ids: ['a'], action: 'ASSIGN_OWNER', tag: null, ownerId: 'u1', status: null, stage: null, lostReason: null, lostNote: null })
    expect(bulkBody('ASSIGN_OWNER', new Set(['a']), '', '')).toEqual({ ids: ['a'], action: 'ASSIGN_OWNER', tag: null, ownerId: null, status: null, stage: null, lostReason: null, lostNote: null })
  })
  it('words the result', () => {
    expect(resultMessage({ done: 1, failed: 0, failures: [] })).toBe('Changed 1 customer.')
    expect(resultMessage({ done: 3, failed: 2, failures: [{ id: 'x', reason: 'Customer not found' }] })).toBe('Changed 3 customers; 2 could not be changed. First problem: Customer not found')
  })
})

describe('campaign choice', () => {
  it('leaves out finished campaigns and marks ones that are not running', () => {
    const list = [{ id: 'c1', name: 'Spring', status: 'ACTIVE' }, { id: 'c2', name: 'Old', status: 'COMPLETED' }, { id: 'c3', name: 'Next', status: 'DRAFT' }]
    expect(campaignChoices(list).map(c => c.id)).toEqual(['c1', 'c3'])
    expect(campaignLabel(list[0])).toBe('Spring')
    expect(campaignLabel(list[2])).toBe('Next (draft)')
    expect(bulkProblem('ADD_TO_CAMPAIGN', 2, '', false, '')).toBe('Choose a campaign')
    expect(bulkProblem('ADD_TO_CAMPAIGN', 2, '', false, 'c1')).toBeNull()
  })
})

describe('bulk bar', () => {
  it('adds a tag to the picked customers', async () => {
    wrap(<BulkBar selected={new Set(['a', 'b'])} tags={[{ tag: 'vip', count: 3 }]} onClear={() => {}} />)
    expect(screen.getByText('2 selected')).toBeTruthy()
    const apply = screen.getByRole('button', { name: 'Apply' }) as HTMLButtonElement
    expect(apply.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Bulk tag'), { target: { value: 'vip' } })
    expect(apply.disabled).toBe(false)
    fireEvent.click(apply)
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk', { ids: ['a', 'b'], action: 'ADD_TAG', tag: 'vip', ownerId: null, status: null, stage: null, lostReason: null, lostNote: null }))
    expect(await screen.findByRole('status')).toHaveProperty('textContent', 'Changed 2 customers.')
  })

  it('sets an owner, or nobody', async () => {
    wrap(<BulkBar selected={new Set(['a'])} tags={[]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk action'), { target: { value: 'ASSIGN_OWNER' } })
    expect((screen.getByRole('button', { name: 'Apply' }) as HTMLButtonElement).disabled).toBe(true)
    await screen.findByRole('option', { name: 'Thandi Zulu' })
    fireEvent.change(screen.getByLabelText('Bulk owner'), { target: { value: '' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk', { ids: ['a'], action: 'ASSIGN_OWNER', tag: null, ownerId: null, status: null, stage: null, lostReason: null, lostNote: null }))
  })

  it('shows what could not be changed', async () => {
    post.mockResolvedValue({ data: { data: { done: 1, failed: 1, failures: [{ id: 'b', reason: 'That person is not a user of this account' }] } } })
    wrap(<BulkBar selected={new Set(['a', 'b'])} tags={[{ tag: 'vip', count: 1 }]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk tag'), { target: { value: 'vip' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    expect((await screen.findByRole('status')).textContent).toContain('1 could not be changed')
  })

  it('shows the server message when the whole call fails', async () => {
    post.mockRejectedValue({ response: { data: { message: 'Change at most 200 customers at a time' } } })
    wrap(<BulkBar selected={new Set(['a'])} tags={[{ tag: 'vip', count: 1 }]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk tag'), { target: { value: 'vip' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    expect((await screen.findByRole('status')).textContent).toBe('Change at most 200 customers at a time')
  })
})

describe('bulk bar: status', () => {
  it('sets the status of the picked customers', async () => {
    wrap(<BulkBar selected={new Set(['a'])} tags={[]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk action'), { target: { value: 'SET_STATUS' } })
    expect((screen.getByRole('button', { name: 'Apply' }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Bulk status'), { target: { value: 'INACTIVE' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk', { ids: ['a'], action: 'SET_STATUS', tag: null, ownerId: null, status: 'INACTIVE', stage: null, lostReason: null, lostNote: null }))
  })
})

describe('select all matching', () => {
  it('offers only when the whole page is picked and more exist', () => {
    expect(selectAllOffer(false, 3, 10, 143)).toBeNull()
    expect(selectAllOffer(true, 10, 10, 10)).toBeNull()
    expect(selectAllOffer(true, 10, 10, 143)).toBe('offer')
    expect(selectAllOffer(true, 143, 10, 143)).toBe('all')
    expect(offerText(143)).toBe('Select all 143 that match')
    expect(offerText(5000)).toBe('Select the first 2000 of 5000 that match')
    expect(allText(143, 143)).toBe('All 143 matching customers are selected.')
    expect(allText(2000, 5000)).toBe('The first 2000 of 5000 matching customers are selected.')
  })
  it('splits into calls of 200 and adds the results up', () => {
    const ids = Array.from({ length: 450 }, (_, i) => `id${i}`)
    expect(chunk(ids).map(c => c.length)).toEqual([200, 200, 50])
    expect(chunk([])).toEqual([])
    expect(mergeResults([{ done: 200, failed: 0, failures: [] }, { done: 190, failed: 10, failures: [{ id: 'x', reason: 'r' }] }])).toEqual({ done: 390, failed: 10, failures: [{ id: 'x', reason: 'r' }] })
  })
})

describe('bulk bar: delete', () => {
  it('is only offered to people who may delete', () => {
    wrap(<BulkBar selected={new Set(['a'])} tags={[]} onClear={() => {}} />)
    expect(screen.queryByRole('button', { name: 'Delete…' })).toBeNull()
  })

  it('asks first, then deletes, and keeps the refused ones picked', async () => {
    perms = new Set(['CUSTOMER_UPDATE', 'CUSTOMER_DELETE'])
    post.mockResolvedValue({ data: { data: { done: 1, failed: 1, failures: [{ id: 'b', reason: "Cannot delete 'B' — 2 unpaid invoices exist. Settle or void them first." }] } } })
    const onKeep = vi.fn(), onResult = vi.fn()
    wrap(<BulkBar selected={new Set(['a', 'b'])} tags={[]} onClear={() => {}} onKeep={onKeep} onResult={onResult} />)
    fireEvent.click(screen.getByRole('button', { name: 'Delete…' }))
    expect(post).not.toHaveBeenCalled()
    expect((await screen.findByRole('alert')).textContent).toContain('Delete 2 customers?')
    fireEvent.click(screen.getByRole('button', { name: 'Yes, delete them' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk/delete', { ids: ['a', 'b'] }))
    await waitFor(() => expect(onKeep).toHaveBeenCalledWith(['b']))
    expect(onResult.mock.calls[0][0]).toContain('Deleted 1 customer; 1 could not be deleted.')
  })

  it('Cancel sends nothing', () => {
    perms = new Set(['CUSTOMER_UPDATE', 'CUSTOMER_DELETE'])
    wrap(<BulkBar selected={new Set(['a'])} tags={[]} onClear={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Delete…' }))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(post).not.toHaveBeenCalled()
    expect(deleteConfirmText(1)).toBe('Delete 1 customer? You can bring them back from the Deleted tab.')
    expect(deleteMessage({ done: 2, failed: 0, failures: [] })).toBe('Deleted 2 customers.')
  })
})

describe('bulk bar: many customers', () => {
  it('sends 450 picked customers in three calls and reports one total', async () => {
    const ids = new Set(Array.from({ length: 450 }, (_, i) => `id${i}`))
    post.mockResolvedValue({ data: { data: { done: 1, failed: 0, failures: [] } } })
    post.mockResolvedValueOnce({ data: { data: { done: 200, failed: 0, failures: [] } } }).mockResolvedValueOnce({ data: { data: { done: 200, failed: 0, failures: [] } } }).mockResolvedValueOnce({ data: { data: { done: 50, failed: 0, failures: [] } } })
    wrap(<BulkBar selected={ids} tags={[{ tag: 'vip', count: 1 }]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk tag'), { target: { value: 'vip' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    expect((await screen.findByRole('status')).textContent).toBe('Changed 450 customers.')
    expect(post).toHaveBeenCalledTimes(3)
    expect((post.mock.calls[0][1] as { ids: string[] }).ids.length).toBe(200)
    expect((post.mock.calls[2][1] as { ids: string[] }).ids.length).toBe(50)
  })
})

describe('bulk bar: stage', () => {
  it('moves leads to a stage', async () => {
    wrap(<BulkBar selected={new Set(['a', 'b'])} tags={[]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk action'), { target: { value: 'SET_STAGE' } })
    expect((screen.getByRole('button', { name: 'Apply' }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Bulk stage'), { target: { value: 'QUALIFIED' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk', { ids: ['a', 'b'], action: 'SET_STAGE', tag: null, ownerId: null, status: null, stage: 'QUALIFIED', lostReason: null, lostNote: null }))
  })

  it('asks why for Lost, and wants a note for "Other"', async () => {
    wrap(<BulkBar selected={new Set(['a'])} tags={[]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk action'), { target: { value: 'SET_STAGE' } })
    fireEvent.change(screen.getByLabelText('Bulk stage'), { target: { value: 'LOST' } })
    const apply = screen.getByRole('button', { name: 'Apply' }) as HTMLButtonElement
    expect(apply.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Bulk lost reason'), { target: { value: 'OTHER' } })
    expect(apply.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Bulk lost note'), { target: { value: ' went quiet ' } })
    expect(apply.disabled).toBe(false)
    fireEvent.click(apply)
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk', { ids: ['a'], action: 'SET_STAGE', tag: null, ownerId: null, status: null, stage: 'LOST', lostReason: 'OTHER', lostNote: 'went quiet' }))
  })

  it('rules', () => {
    expect(bulkProblem('SET_STAGE', 1, '', false, '', '', '')).toBe('Choose a stage')
    expect(bulkProblem('SET_STAGE', 1, '', false, '', '', 'WON')).toBeNull()
    expect(bulkProblem('SET_STAGE', 1, '', false, '', '', 'LOST', '')).toBe('Choose why the lead was lost.')
  })
})

describe('bulk bar: blocking asks first', () => {
  it('needs a second click before blocking, and Cancel sends nothing', async () => {
    wrap(<BulkBar selected={new Set(['a', 'b'])} tags={[]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk action'), { target: { value: 'SET_STATUS' } })
    fireEvent.change(screen.getByLabelText('Bulk status'), { target: { value: 'BLOCKED' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    expect(post).not.toHaveBeenCalled()
    expect((await screen.findByRole('alert')).textContent).toContain('Block 2 customers?')
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    fireEvent.click(screen.getByRole('button', { name: 'Yes, block them' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/customers/bulk', { ids: ['a', 'b'], action: 'SET_STATUS', tag: null, ownerId: null, status: 'BLOCKED', stage: null, lostReason: null, lostNote: null }))
  })

  it('does not ask for the other statuses', () => {
    expect(needsConfirm('SET_STATUS', 'INACTIVE')).toBe(false)
    expect(needsConfirm('ADD_TAG', 'BLOCKED')).toBe(false)
    expect(needsConfirm('SET_STATUS', 'BLOCKED')).toBe(true)
    expect(confirmText(1)).toContain('Block 1 customer?')
  })
})

describe('bulk bar: campaigns', () => {
  it('adds the picked customers to a campaign', async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.includes('campaigns') ? [{ id: 'c1', name: 'Spring', status: 'ACTIVE' }] : { content: [] } } }))
    post.mockResolvedValue({ data: { data: { added: 2, alreadyIn: 1, skipped: 0 } } })
    wrap(<BulkBar selected={new Set(['a', 'b', 'c'])} tags={[]} onClear={() => {}} />)
    fireEvent.change(screen.getByLabelText('Bulk action'), { target: { value: 'ADD_TO_CAMPAIGN' } })
    await screen.findByRole('option', { name: 'Spring' })
    fireEvent.change(screen.getByLabelText('Bulk campaign'), { target: { value: 'c1' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/crm/campaigns/c1/people', { customerIds: ['a', 'b', 'c'] }))
    expect((await screen.findByRole('status')).textContent).toBe('2 people added, 1 already in.')
  })
})

describe('list wiring', () => {
  it('only people who can update see the boxes, and picking resets with the list', () => {
    const src = readFileSync('src/pages/customers/CustomersPage.tsx', 'utf8')
    expect(src).toContain("usePermission('CUSTOMER_UPDATE')")
    expect(src).toContain('pick={canBulk ?')
    expect(src).toContain('setSearchSeen(debouncedSearch + filterKey + sort); setPage(0); setPicked(new Set())')
    expect(src).toContain('if (pageSeen !== page) { setPageSeen(page); setPicked(new Set()) }')
  })
})
