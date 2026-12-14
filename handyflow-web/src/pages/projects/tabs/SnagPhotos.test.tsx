// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { SnagPhotos } from './SnagPhotos'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
const perms = vi.hoisted(() => ({ have: new Set<string>() }))
vi.mock('../../../api/client', () => ({ apiClient: api }))
vi.mock('../../../hooks/usePermission', () => ({ usePermission: (p: string) => perms.have.has(p) }))
vi.mock('../../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() } }))

const BASE = '/api/v1/projects/snags/s1/photo-files'
function mount(files: unknown[] = []) {
  api.get.mockResolvedValue({ data: files })
  api.post.mockResolvedValue({ data: {} })
  return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SnagPhotos snagId="s1" /></QueryClientProvider>)
}
const file = (name: string, type: string, size = 1000) => new File([new Uint8Array(size)], name, { type })

describe('SnagPhotos', () => {
  beforeEach(() => { vi.clearAllMocks(); perms.have = new Set(['PM_READ']) })
  afterEach(() => cleanup())

  it('shows nothing to a read-only person when there are no photos', async () => {
    const { container } = mount()
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(container.textContent).toBe('')
  })

  it('lists the uploaded photos', async () => {
    mount([{ id: 'e1', fileName: 'crack.jpg', fileSizeBytes: 1000 }])
    expect(await screen.findByText('crack.jpg')).toBeTruthy()
    expect(screen.queryByText('Add photo')).toBeNull()
  })

  it('uploads a photo to the right address', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    const input = (await screen.findByLabelText('Photo file')) as HTMLInputElement
    fireEvent.change(input, { target: { files: [file('wall.jpg', 'image/jpeg')] } })
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][0]).toBe(BASE)
    expect((api.post.mock.calls[0][1] as FormData).get('file')).toBeTruthy()
  })

  it('refuses a PDF without calling the server', async () => {
    perms.have = new Set(['PM_READ', 'PM_WRITE'])
    mount()
    const input = (await screen.findByLabelText('Photo file')) as HTMLInputElement
    fireEvent.change(input, { target: { files: [file('plan.pdf', 'application/pdf')] } })
    expect(await screen.findByText('Only photos (JPG, PNG, WebP or HEIC) can be added.')).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
})
