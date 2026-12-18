import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const get = vi.fn(), post = vi.fn(), del = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), delete: (...a: unknown[]) => del(...a) } }))
vi.mock('../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() }, errorMessage: () => '' }))

import { TaskWatchButton } from './TaskWatchButton'

const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><TaskWatchButton taskId="t1" /></QueryClientProvider>)

describe('TaskWatchButton', () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); del.mockReset() })
  afterEach(cleanup)

  it('offers Follow when you are not following, and calls watch', async () => {
    get.mockResolvedValue({ data: { watching: false, watchers: [] } }); post.mockResolvedValue({})
    wrap()
    fireEvent.click(await screen.findByText('Follow'))
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/tasks/t1/watch'))
    expect(screen.getByText('Nobody is following this task.')).toBeTruthy()
  })

  it('offers Stop following when you are, and names the followers', async () => {
    get.mockResolvedValue({ data: { watching: true, watchers: [{ id: 'u1', name: 'Sam Dube' }] } }); del.mockResolvedValue({})
    wrap()
    fireEvent.click(await screen.findByText('Stop following'))
    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/tasks/t1/watch'))
    expect(screen.getByText('Following: Sam Dube')).toBeTruthy()
  })
})
