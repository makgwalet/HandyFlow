import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

vi.mock('../../api/client', () => ({ apiClient: { get: vi.fn().mockResolvedValue({ data: [] }) } }))
vi.mock('../../theme/ThemeContext', () => ({ useTheme: () => ({ prefs: { pinnedModules: [], sidebar: 'FULL' }, isLoaded: true, isSupportSession: false, user: null, updateMine: () => {} }) }))
vi.mock('../layout/NotificationDrawer', () => ({ NotificationDrawer: () => null }))
vi.mock('./CustomizerDrawer', () => ({ CustomizerDrawer: () => null }))
vi.mock('../account/AccountNotices', () => ({ AccountNotices: () => null }))
import { AppShell } from './AppShell'

const at = (path: string) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[path]}><Routes><Route element={<AppShell />}><Route path="*" element={<p>The page</p>} /></Route></Routes></MemoryRouter></QueryClientProvider>)
afterEach(cleanup)

it('has no menu beside the home page, which shows the same links itself', async () => {
  at('/dashboard')
  expect(await screen.findByText('The page')).toBeTruthy()
  expect(screen.queryByLabelText('Main navigation')).toBeNull(); expect(screen.queryByLabelText('Open navigation')).toBeNull()
  expect(screen.getByRole('link', { name: 'HandyFlow home' })).toBeTruthy()
})

it('keeps the menu on every other page', async () => {
  at('/settings')
  expect(await screen.findByLabelText('Main navigation')).toBeTruthy(); expect(screen.getByLabelText('Open navigation')).toBeTruthy()
})
