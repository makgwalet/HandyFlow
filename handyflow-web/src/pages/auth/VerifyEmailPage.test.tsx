import { StrictMode } from 'react'
import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
import { useAuthStore } from '../../store/auth.store'
import { VerifyEmailPage } from './VerifyEmailPage'

// StrictMode as in main.tsx: it starts every effect twice, which is how the page came to wait for ever.
const show = (at: string) => render(
  <StrictMode><QueryClientProvider client={new QueryClient()}><MemoryRouter initialEntries={[at]}><Routes>
    <Route path="/verify-email" element={<VerifyEmailPage />} />
  </Routes></MemoryRouter></QueryClientProvider></StrictMode>)

beforeEach(() => { api.post.mockReset(); useAuthStore.getState().logout() })
afterEach(cleanup)

describe('the link in the welcome email', () => {
  it('says that it does not work when the server refuses it', async () => {
    api.post.mockRejectedValue({ response: { status: 400, data: { errorCode: 'INVALID_VERIFICATION_TOKEN', message: 'Invalid verification link' } } })
    show('/verify-email?token=abc')
    expect(await screen.findByRole('heading', { name: 'This link does not work' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Sign in' })).toBeTruthy()
  })

  it('confirms once and says so', async () => {
    api.post.mockResolvedValue({ data: null })
    show('/verify-email?token=abc')
    expect(await screen.findByRole('heading', { name: 'Your address is confirmed' })).toBeTruthy()
    expect(api.post.mock.calls).toEqual([['/api/v1/auth/verify-email', { token: 'abc' }]])
  })

  it('asks nothing when the address is not complete', () => {
    show('/verify-email')
    expect(screen.getByRole('heading', { name: 'This link does not work' })).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
  })
})
