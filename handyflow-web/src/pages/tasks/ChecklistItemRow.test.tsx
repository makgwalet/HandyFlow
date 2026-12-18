import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { ChecklistItemRow } from './ChecklistItemRow'
import { canTickItem, itemOwnerPatch } from './tasks.logic'
import type { ChecklistItem } from './tasks.types'

afterEach(cleanup)

const item = (over: Partial<ChecklistItem> = {}): ChecklistItem => ({
  id: 'i1', text: 'Order stock', completed: false, sortOrder: 0, createdAt: '2026-12-01T00:00:00Z', completedAt: null,
  assigneeId: null, assigneeName: null, dueDate: null, overdue: false, ...over,
})
const users = [{ id: 'u1', name: 'Sam Dube' }, { id: 'u2', name: 'Lerato Nkosi' }]

describe('canTickItem', () => {
  it('lets the item owner tick it on a task they cannot change', () => {
    expect(canTickItem(false, 'u1', { assigneeId: 'u1' })).toBe(true)
    expect(canTickItem(false, 'u2', { assigneeId: 'u1' })).toBe(false)
    expect(canTickItem(false, undefined, { assigneeId: null })).toBe(false)
    expect(canTickItem(true, 'u2', { assigneeId: null })).toBe(true)
  })
})

describe('itemOwnerPatch', () => {
  it('sends a clear flag for an empty value, never a bare null', () => {
    expect(itemOwnerPatch('owner', '')).toEqual({ clearAssignee: true })
    expect(itemOwnerPatch('due', '')).toEqual({ clearDueDate: true })
    expect(itemOwnerPatch('owner', 'u1')).toEqual({ assigneeId: 'u1' })
    expect(itemOwnerPatch('due', '2026-12-20')).toEqual({ dueDate: '2026-12-20' })
  })
})

describe('ChecklistItemRow', () => {
  it('ticks and changes owner and date when editable', () => {
    const onToggle = vi.fn(), onChange = vi.fn()
    render(<ChecklistItemRow item={item()} users={users} canEdit canTick onToggle={onToggle} onDelete={vi.fn()} onChange={onChange} />)
    fireEvent.click(screen.getByLabelText('Done: Order stock'))
    expect(onToggle).toHaveBeenCalledWith(true)
    fireEvent.change(screen.getByLabelText('Owner of Order stock'), { target: { value: 'u2' } })
    expect(onChange).toHaveBeenLastCalledWith({ assigneeId: 'u2' })
    fireEvent.change(screen.getByLabelText('Due date of Order stock'), { target: { value: '' } })
    expect(onChange).toHaveBeenCalled()
  })

  it('is read-only with the owner and date as text, and the tick box off when not allowed', () => {
    render(<ChecklistItemRow item={item({ assigneeName: 'Sam Dube', dueDate: '2026-12-20' })} users={users} canEdit={false} canTick={false}
      onToggle={vi.fn()} onDelete={vi.fn()} onChange={vi.fn()} />)
    expect((screen.getByLabelText('Done: Order stock') as HTMLInputElement).disabled).toBe(true)
    expect(screen.getByText('Sam Dube')).toBeTruthy()
    expect(screen.getByText('2026-12-20')).toBeTruthy()
    expect(screen.queryByLabelText('Delete Order stock')).toBeNull()
    expect(screen.queryByLabelText('Owner of Order stock')).toBeNull()
  })

  it('lets the item owner tick even when the rest is read-only', () => {
    const onToggle = vi.fn()
    render(<ChecklistItemRow item={item({ assigneeId: 'u1', assigneeName: 'Sam Dube' })} users={users} canEdit={false} canTick onToggle={onToggle} onDelete={vi.fn()} onChange={vi.fn()} />)
    fireEvent.click(screen.getByLabelText('Done: Order stock'))
    expect(onToggle).toHaveBeenCalledWith(true)
  })
})
