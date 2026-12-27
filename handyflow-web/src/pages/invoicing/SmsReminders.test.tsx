import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, cleanup } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { readItems, readView, statusNote } from './smsReminders.logic'
import SmsLogSection from '../settings/SmsLogSection'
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

describe('the latest texts', () => {
  beforeEach(() => { vi.mocked(apiClient.get).mockReset() })
  afterEach(cleanup)
  const wrap = () => render(<QueryClientProvider client={new QueryClient()}><SmsLogSection /></QueryClientProvider>)
  it('says whether texts reach anybody, and lists them', async () => {
    vi.mocked(apiClient.get).mockImplementation(async (u: string) => ({ data: { data: u.endsWith('/recent') ? [{ id: 'a', to: '+27821234567', body: 'Please pay', status: 'FAILED', attempts: 3, lastError: 'no credit' }] : { enabled: true, providerLive: false } } }))
    wrap()
    expect(await screen.findByText(/No SMS provider is connected/)).toBeTruthy()
    expect(await screen.findByText('Failed (no credit)')).toBeTruthy()
  })
  it('shows a failure', async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error('x'))
    wrap()
    expect(await screen.findByText('The texts could not be loaded')).toBeTruthy()
  })
})
