import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { TagEditor } from './TagEditor'
import { addTag, filterTasks, NO_FILTERS, tagsOnTasks } from './tasks.logic'
import type { Task } from './tasks.types'

afterEach(cleanup)

const task = (id: string, tags?: string[], title = id): Task => ({
  id, boardId: 'b', columnId: 'c', columnName: null, title, description: null, priority: 'NORMAL', status: 'TODO',
  assigneeId: null, assigneeName: null, dueDate: null, overdue: false, estimatedHours: null, loggedHours: null, sortOrder: 0,
  linkedEntityType: null, linkedEntityId: null, commentCount: 0, checklistTotal: 0, checklistCompleted: 0, comments: [],
  createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z', completedAt: null, tags,
})

describe('addTag', () => {
  it('trims, squeezes spaces and ignores blanks', () => {
    expect(addTag([], '  site   visit ')).toEqual(['site visit'])
    expect(addTag(['a'], '   ')).toEqual(['a'])
  })
  it('ignores a repeat in any letter case, a too-long tag and a full list', () => {
    expect(addTag(['Urgent'], 'urgent')).toEqual(['Urgent'])
    expect(addTag([], 'x'.repeat(31))).toEqual([])
    const ten = Array.from({ length: 10 }, (_, i) => `t${i}`)
    expect(addTag(ten, 'more')).toEqual(ten)
  })
})

describe('tag filter', () => {
  const tasks = [task('1', ['Urgent', 'Quote']), task('2', ['site visit']), task('3', undefined)]
  it('shows only tasks carrying the chosen tag, in any letter case', () => {
    expect(filterTasks(tasks, { ...NO_FILTERS, tag: 'urgent' }).map(t => t.id)).toEqual(['1'])
  })
  it('lists nothing extra when no tag is chosen, and search finds tags', () => {
    expect(filterTasks(tasks, NO_FILTERS)).toHaveLength(3)
    expect(filterTasks(tasks, { ...NO_FILTERS, q: 'site' }).map(t => t.id)).toEqual(['2'])
  })
  it('collects each tag once, alphabetically', () => {
    expect(tagsOnTasks([...tasks, task('4', ['URGENT'])])).toEqual(['Quote', 'site visit', 'Urgent'])
  })
})

describe('TagEditor', () => {
  it('adds a tag on Enter and removes one with its cross', () => {
    const onChange = vi.fn()
    render(<TagEditor value={['Quote']} onChange={onChange} />)
    const input = screen.getByLabelText('Add a tag')
    fireEvent.change(input, { target: { value: 'Urgent' } })
    fireEvent.keyDown(input, { key: 'Enter' })
    expect(onChange).toHaveBeenLastCalledWith(['Quote', 'Urgent'])
    fireEvent.click(screen.getByLabelText('Remove tag Quote'))
    expect(onChange).toHaveBeenLastCalledWith([])
  })
  it('adds on a typed comma', () => {
    const onChange = vi.fn()
    render(<TagEditor value={[]} onChange={onChange} />)
    fireEvent.change(screen.getByLabelText('Add a tag'), { target: { value: 'Rush,' } })
    expect(onChange).toHaveBeenCalledWith(['Rush'])
  })
  it('is read-only when disabled', () => {
    render(<TagEditor value={['Quote']} onChange={vi.fn()} disabled />)
    expect(screen.queryByLabelText('Add a tag')).toBeNull()
    expect(screen.queryByLabelText('Remove tag Quote')).toBeNull()
    expect(screen.getByText('Quote')).toBeTruthy()
  })
})
