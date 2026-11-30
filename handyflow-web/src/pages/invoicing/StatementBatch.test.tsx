import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { lastMonthEnd, readPreview, readResult, resultText, willSend } from './statementBatch.logic'
import StatementBatchPanel from './StatementBatchPanel'
import { apiClient } from '../../api/client'

vi.mock('../../api/client')

const preview = { periodTo: '2026-10-31', cut: false, counts: { SEND: 1, NO_EMAIL: 1 },
  lines: [{ customerId: 'a', name: 'Acme', email: 'a@acme.co.za', balance: 100, decision: 'SEND' }, { customerId: 'b', name: 'Beta', email: null, balance: 50, decision: 'NO_EMAIL' }] }

describe('statement batch logic', () => {
  it('reads tolerant shapes', () => {
    expect(readPreview(null)).toBeNull()
    expect(readPreview({})).toBeNull()
    expect(readPreview(preview)?.lines).toHaveLength(2)
    expect(willSend(readPreview(preview))).toBe(1)
    expect(willSend(null)).toBe(0)
    expect(readResult({ periodTo: 'x', queued: 2, failed: 1, counts: {}, cut: true })?.queued).toBe(2)
  })
  it('finds the last month end', () => {
    expect(lastMonthEnd(new Date(2026, 10, 3))).toBe('2026-10-31')
    expect(lastMonthEnd(new Date(2026, 0, 15))).toBe('2025-12-31')
  })
  it('words the result', () => {
    expect(resultText({ periodTo: 'x', queued: 1, failed: 0, counts: {}, cut: false })).toBe('1 statement queued for sending.')
    expect(resultText({ periodTo: 'x', queued: 3, failed: 2, counts: {}, cut: true })).toContain('2 could not be queued')
  })
})

describe('StatementBatchPanel', () => {
  beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.post).mockReset() })
  afterEach(cleanup)
  it('previews, asks twice, then sends', async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: preview } })
    vi.mocked(apiClient.post).mockResolvedValue({ data: { data: { periodTo: '2026-10-31', queued: 1, failed: 0, counts: {}, cut: false } } })
    render(<StatementBatchPanel />)
    fireEvent.click(screen.getByText('Email month-end statements'))
    fireEvent.click(screen.getByText('See who gets one'))
    fireEvent.click(await screen.findByText('Send 1 statement'))
    expect(apiClient.post).not.toHaveBeenCalled()
    expect(screen.getByText('No usable email address')).toBeTruthy()
    fireEvent.click(screen.getByText('Yes, send'))
    expect(await screen.findByText('1 statement queued for sending.')).toBeTruthy()
    expect(vi.mocked(apiClient.post).mock.calls[0][0]).toBe('/api/v1/invoicing/statements/send')
  })
  it('shows a refusal from the server', async () => {
    vi.mocked(apiClient.get).mockRejectedValue({ response: { data: { message: 'Limited to a branch' } } })
    render(<StatementBatchPanel />)
    fireEvent.click(screen.getByText('Email month-end statements'))
    fireEvent.click(screen.getByText('See who gets one'))
    expect((await screen.findByRole('alert')).textContent).toContain('Limited to a branch')
  })
  it('offers nothing to send when nobody qualifies', async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { periodTo: 'x', lines: [], counts: {}, cut: false } } })
    render(<StatementBatchPanel />)
    fireEvent.click(screen.getByText('Email month-end statements'))
    fireEvent.click(screen.getByText('See who gets one'))
    expect(await screen.findByText('No customer owes anything as at this date.')).toBeTruthy()
    expect(screen.queryByText(/^Send \d/)).toBeNull()
  })
})
