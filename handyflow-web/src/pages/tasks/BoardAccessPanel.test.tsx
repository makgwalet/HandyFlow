import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'

const save = vi.fn()
let access: { visibility: 'COMPANY' | 'MEMBERS'; members: { id: string; name: string }[] } = { visibility: 'COMPANY', members: [] }

vi.mock('./tasks.api', () => ({
  useBoardAccess: () => ({ data: access, isLoading: false, isError: false }),
  useBoardAccessLog: () => ({ data: [{ id: 'l1', userId: 'u9', userName: 'Ann Admin', kind: 'ADMIN_OPENED', detail: null, createdAt: '2026-12-18T08:00:00Z' }] }),
  useAssignableUsers: () => ({ data: [{ id: 'u1', name: 'Sam Dube' }, { id: 'u2', name: 'Lerato Nkosi' }] }),
  useSaveBoardAccess: () => ({ mutate: save, isPending: false }),
}))
vi.mock('../../store/toast.store', () => ({ toast: { success: vi.fn(), error: vi.fn() }, errorMessage: () => '' }))

import { BoardAccessPanel } from './BoardAccessPanel'

describe('BoardAccessPanel', () => {
  beforeEach(() => { save.mockReset(); access = { visibility: 'COMPANY', members: [] } })
  afterEach(cleanup)

  it('shows a company board with no member list', () => {
    render(<BoardAccessPanel boardId="b1" />)
    expect(screen.queryByText('Sam Dube')).toBeNull()
    expect(screen.getByText('Ann Admin', { exact: false })).toBeTruthy()
  })

  it('will not save a members-only board with nobody chosen', () => {
    render(<BoardAccessPanel boardId="b1" />)
    fireEvent.click(screen.getByLabelText(/Only chosen people/))
    expect(screen.getByRole('alert').textContent).toMatch(/at least one person/)
    fireEvent.click(screen.getByText('Save access'))
    expect(save).not.toHaveBeenCalled()
  })

  it('saves the chosen people', () => {
    render(<BoardAccessPanel boardId="b1" />)
    fireEvent.click(screen.getByLabelText(/Only chosen people/))
    fireEvent.click(screen.getByLabelText('Lerato Nkosi'))
    fireEvent.click(screen.getByText('Save access'))
    expect(save.mock.calls[0][0]).toEqual({ visibility: 'MEMBERS', memberIds: ['u2'] })
  })

  it('switching back to everyone saves no member list', () => {
    access = { visibility: 'MEMBERS', members: [{ id: 'u1', name: 'Sam Dube' }] }
    render(<BoardAccessPanel boardId="b1" />)
    fireEvent.click(screen.getByLabelText(/Everyone who can use Tasks/))
    fireEvent.click(screen.getByText('Save access'))
    expect(save.mock.calls[0][0]).toEqual({ visibility: 'COMPANY', memberIds: [] })
  })

  it('keeps a suspended member listed so they can be removed', () => {
    access = { visibility: 'MEMBERS', members: [{ id: 'u7', name: 'Gone Person' }] }
    render(<BoardAccessPanel boardId="b1" />)
    expect(screen.getByLabelText('Gone Person')).toBeTruthy()
  })
})
