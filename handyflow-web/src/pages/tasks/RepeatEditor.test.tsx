import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { RepeatEditor } from './RepeatEditor'
import { repeatLabel, repeatProblem } from './tasks.logic'

afterEach(cleanup)

describe('repeat logic', () => {
  it('words the setting', () => {
    expect(repeatLabel('WEEK', 1)).toBe('every week')
    expect(repeatLabel('MONTH', 3)).toBe('every 3 months')
    expect(repeatLabel(null, null)).toBe('')
  })
  it('needs a due date and a whole number from 1 to 99', () => {
    expect(repeatProblem('', '1', null)).toBeNull()
    expect(repeatProblem('WEEK', '1', null)).toMatch(/due date/)
    expect(repeatProblem('WEEK', '0', '2026-12-20')).toMatch(/1 to 99/)
    expect(repeatProblem('WEEK', '2.5', '2026-12-20')).toMatch(/1 to 99/)
    expect(repeatProblem('WEEK', '100', '2026-12-20')).toMatch(/1 to 99/)
    expect(repeatProblem('WEEK', '2', '2026-12-20')).toBeNull()
  })
})

describe('RepeatEditor', () => {
  it('turns repeating on with a weekly default and off again', () => {
    const onChange = vi.fn()
    const { rerender } = render(<RepeatEditor unit="" every="" dueDate="2026-12-20" onChange={onChange} />)
    expect(screen.queryByLabelText('Repeat every')).toBeNull()
    fireEvent.change(screen.getByLabelText('Repeats'), { target: { value: 'ON' } })
    expect(onChange).toHaveBeenLastCalledWith('WEEK', '1')
    rerender(<RepeatEditor unit="WEEK" every="1" dueDate="2026-12-20" onChange={onChange} />)
    fireEvent.change(screen.getByLabelText('Repeats'), { target: { value: '' } })
    expect(onChange).toHaveBeenLastCalledWith('', '1')
  })

  it('changes the count and the unit', () => {
    const onChange = vi.fn()
    render(<RepeatEditor unit="WEEK" every="1" dueDate="2026-12-20" onChange={onChange} />)
    fireEvent.change(screen.getByLabelText('Repeat every'), { target: { value: '3' } })
    expect(onChange).toHaveBeenLastCalledWith('WEEK', '3')
    fireEvent.change(screen.getByLabelText('Repeat unit'), { target: { value: 'MONTH' } })
    expect(onChange).toHaveBeenLastCalledWith('MONTH', '1')
  })

  it('tells the person a due date is needed', () => {
    render(<RepeatEditor unit="WEEK" every="1" dueDate={null} onChange={vi.fn()} />)
    expect(screen.getByRole('alert').textContent).toMatch(/due date/)
  })

  it('is read-only when disabled', () => {
    render(<RepeatEditor unit="WEEK" every="1" dueDate="2026-12-20" disabled onChange={vi.fn()} />)
    expect((screen.getByLabelText('Repeats') as HTMLSelectElement).disabled).toBe(true)
    expect((screen.getByLabelText('Repeat every') as HTMLInputElement).disabled).toBe(true)
  })
})
