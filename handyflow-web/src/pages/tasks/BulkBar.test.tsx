import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { BulkBar } from './BulkBar'
import { bulkBody, bulkMessage, bulkProblem } from './tasks.logic'
import type { Column } from './tasks.types'

afterEach(cleanup)
const columns = [{ id: 'c1', name: 'To do' }, { id: 'c2', name: 'Done' }] as unknown as Column[]
const users = [{ id: 'u1', name: 'Sam Dube' }]

describe('bulk logic', () => {
  it('says what is still missing', () => {
    expect(bulkProblem('', '', 2)).toMatch(/what to change/)
    expect(bulkProblem('PRIORITY', '', 2)).toMatch(/priority/)
    expect(bulkProblem('MOVE', '', 2)).toMatch(/list/)
    expect(bulkProblem('ADD_TAG', '  ', 2)).toMatch(/tag/)
    expect(bulkProblem('ASSIGN', '', 0)).toMatch(/at least one/)
    expect(bulkProblem('ASSIGN', '', 2)).toBeNull()
    expect(bulkProblem('DUE_DATE', '', 2)).toBeNull()
  })
  it('turns an empty owner or date into nothing to set, so the server removes it', () => {
    expect(bulkBody(['a'], 'ASSIGN', '')).toEqual({ taskIds: ['a'], action: 'ASSIGN', assigneeId: null })
    expect(bulkBody(['a'], 'DUE_DATE', '')).toEqual({ taskIds: ['a'], action: 'DUE_DATE', dueDate: null })
    expect(bulkBody(['a'], 'ADD_TAG', ' Rush ')).toEqual({ taskIds: ['a'], action: 'ADD_TAG', tag: 'Rush' })
  })
  it('words the result', () => {
    expect(bulkMessage({ changed: 1, failed: [] })).toBe('1 task changed')
    expect(bulkMessage({ changed: 3, failed: [{ reason: 'Task not found' }, { reason: 'Task not found' }] })).toBe('3 tasks changed, 2 not changed (Task not found)')
  })
})

describe('BulkBar', () => {
  it('cannot apply until a change and its value are chosen', () => {
    const onApply = vi.fn()
    render(<BulkBar ids={['a', 'b']} columns={columns} users={users} busy={false} onApply={onApply} onClear={vi.fn()} />)
    const apply = screen.getByText('Apply') as HTMLButtonElement
    expect(apply.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('What to change'), { target: { value: 'PRIORITY' } })
    expect(apply.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Priority'), { target: { value: 'HIGH' } })
    expect(apply.disabled).toBe(false)
    fireEvent.click(apply)
    expect(onApply).toHaveBeenCalledWith({ taskIds: ['a', 'b'], action: 'PRIORITY', priority: 'HIGH' })
  })

  it('unassigns when no owner is chosen', () => {
    const onApply = vi.fn()
    render(<BulkBar ids={['a']} columns={columns} users={users} busy={false} onApply={onApply} onClear={vi.fn()} />)
    fireEvent.change(screen.getByLabelText('What to change'), { target: { value: 'ASSIGN' } })
    fireEvent.click(screen.getByText('Apply'))
    expect(onApply).toHaveBeenCalledWith({ taskIds: ['a'], action: 'ASSIGN', assigneeId: null })
  })

  it('is off while busy and when nothing is selected', () => {
    render(<BulkBar ids={[]} columns={columns} users={users} busy={false} onApply={vi.fn()} onClear={vi.fn()} />)
    fireEvent.change(screen.getByLabelText('What to change'), { target: { value: 'ASSIGN' } })
    expect((screen.getByText('Apply') as HTMLButtonElement).disabled).toBe(true)
  })
})
