import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('../api/pos', () => ({
  currentSession: vi.fn(), openSession: vi.fn(), closeSession: vi.fn(), posSettings: vi.fn(), movements: vi.fn(), addMovement: vi.fn(),
}))
import * as api from '../api/pos'
import { Shift } from './Shift'
const m = api as unknown as Record<string, ReturnType<typeof vi.fn>>

beforeEach(() => {
  cleanup(); Object.values(m).forEach((f) => f.mockReset())
  m.currentSession.mockResolvedValue({ id: 'sess1', sessionNumber: 'S-1', openingFloat: 500, transactionCount: 0, totalSales: 0, openedByName: 'Thandi' })
  m.movements.mockResolvedValue([])
})
afterEach(cleanup)

describe('Shift cash movements', () => {
  it('is hidden when the business has not switched cash movements on', async () => {
    m.posSettings.mockResolvedValue({ cashMovements: false })
    render(<Shift online />)
    await screen.findByText(/Shift S-1/)
    await waitFor(() => expect(m.posSettings).toHaveBeenCalled())
    expect(screen.queryByLabelText('Cash movements')).toBeNull()
  })

  it('refuses a paid-out with no reason, then saves a drop with one key', async () => {
    m.posSettings.mockResolvedValue({ cashMovements: true })
    m.addMovement.mockResolvedValue({ id: 'm1', type: 'DROP', amount: 1000 })
    render(<Shift online />)
    await screen.findByLabelText('Cash movements')
    fireEvent.click(screen.getByRole('button', { name: 'Paid out' }))
    fireEvent.change(screen.getByLabelText('Amount (R)'), { target: { value: '50' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save entry' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/what the money was paid out for/)
    expect(m.addMovement).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Drop to safe' }))
    fireEvent.change(screen.getByLabelText('Amount (R)'), { target: { value: '1000' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save entry' }))
    await waitFor(() => expect(m.addMovement).toHaveBeenCalledTimes(1))
    expect(m.addMovement.mock.calls[0][1]).toMatchObject({ type: 'DROP', amount: 1000 })
    expect(m.addMovement.mock.calls[0][1].clientKey).toBeTruthy()
  })
})
