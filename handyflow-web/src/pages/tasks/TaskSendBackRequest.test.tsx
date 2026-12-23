import { describe, it, expect, vi } from 'vitest'
import { waitFor, renderHook } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const post = vi.fn().mockResolvedValue({ data: {} })
vi.mock('../../api/client', () => ({ apiClient: { post: (...a: unknown[]) => post(...a) } }))
import { useReturnApproval } from './tasks.api'
import { useToastStore } from '../../store/toast.store'

describe('the request', () => {
  it('posts the comment and refreshes what the server changed', async () => {
    const qc = new QueryClient(); const inv = vi.spyOn(qc, 'invalidateQueries')
    const { result } = renderHook(() => useReturnApproval('t9'), { wrapper: ({ children }) => <QueryClientProvider client={qc}>{children}</QueryClientProvider> })
    result.current.mutate('Add the totals')
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/tasks/t9/return-approval', { comment: 'Add the totals' }))
    await waitFor(() => expect(inv).toHaveBeenCalledTimes(4))
    const keys = inv.mock.calls.map(c => JSON.stringify((c[0] as { queryKey: unknown }).queryKey))
    expect(useToastStore.getState().toasts.some(t => t.kind === 'success' && t.message === 'Sent back with your comment.')).toBe(true)
    expect(keys).toEqual(['["tasks","assignment","t9"]', '["tasks","waiting-for-me"]', '["task-activity","t9"]', '["tasks","board"]'])
  })
  it('says so when the server refuses, and refreshes nothing', async () => {
    useToastStore.setState({ toasts: [] })
    post.mockRejectedValueOnce({ response: { data: { message: 'Only Bob Boss or a Tasks administrator can send this task back.' } } })
    const qc = new QueryClient(); const inv = vi.spyOn(qc, 'invalidateQueries')
    const { result } = renderHook(() => useReturnApproval('t9'), { wrapper: ({ children }) => <QueryClientProvider client={qc}>{children}</QueryClientProvider> })
    result.current.mutate('Add the totals')
    await waitFor(() => expect(useToastStore.getState().toasts.some(t => t.kind === 'error')).toBe(true))
    expect(useToastStore.getState().toasts.find(t => t.kind === 'error')!.message).toContain('Only Bob Boss')
    expect(inv).not.toHaveBeenCalled()
  })
})
