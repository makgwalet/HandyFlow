import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { readItems, readView, statusNote } from './smsReminders.logic'
import SmsRemindersSection from '../settings/SmsRemindersSection'
import { apiClient } from '../../api/client'

vi.mock('../../api/client')

describe('sms logic', () => {
  it('reads tolerant shapes', () => {
    expect(readView(null)).toBeNull()
    expect(readView({ enabled: true, providerLive: true })).toEqual({ enabled: true, providerLive: true })
    expect(readView({ enabled: false })).toEqual({ enabled: false, providerLive: false })
    expect(readItems('x')).toEqual([])
    expect(readItems([{ id: 'a', to: '+27821234567', body: 'hi', status: 'SENT', attempts: 1 }])[0].status).toBe('SENT')
  })
  it('says when no provider is connected', () => {
    expect(statusNote({ enabled: true, providerLive: false })).toContain('only logged')
    expect(statusNote({ enabled: false, providerLive: true })).toContain('email only')
    expect(statusNote({ enabled: true, providerLive: true })).toContain('texted')
  })
})

describe('SmsRemindersSection', () => {
  beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset() })
  afterEach(cleanup)
  const wrap = () => render(<QueryClientProvider client={new QueryClient()}><SmsRemindersSection /></QueryClientProvider>)
  it('switches reminders on', async () => {
    vi.mocked(apiClient.get).mockImplementation(async (u: string) => ({ data: { data: u.endsWith('/recent') ? [] : { enabled: false, providerLive: true } } }))
    vi.mocked(apiClient.put).mockResolvedValue({ data: { data: { enabled: true, providerLive: true } } })
    wrap()
    fireEvent.click(await screen.findByLabelText('Send SMS reminders'))
    await vi.waitFor(() => expect(apiClient.put).toHaveBeenCalledWith('/api/v1/invoicing/sms-reminders', { enabled: true }))
  })
  it('shows a failure', async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { enabled: false, providerLive: true } } })
    vi.mocked(apiClient.put).mockRejectedValue({ response: { data: { message: 'Not allowed' } } })
    wrap()
    fireEvent.click(await screen.findByLabelText('Send SMS reminders'))
    expect((await screen.findByRole('alert')).textContent).toContain('Not allowed')
  })
})
