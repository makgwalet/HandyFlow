import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Car, Package } from 'lucide-react'

const get = vi.hoisted(() => vi.fn())
vi.mock('../api/client', () => ({ apiClient: { get } }))
import { menuRows } from '../pages/billing/billing.fixtures'
import { categoryLabel, moduleIcon, moduleTone, readable } from './moduleCatalogue'
import { useSubscribedModules } from './modules'

const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{children}</QueryClientProvider>
const mine = (...rows: object[]) => (url: string) => Promise.resolve({ data: url.endsWith('/mine') ? rows : menuRows })
afterEach(() => { cleanup(); get.mockReset() })

describe('module names come from the server', () => {
  it('the free core first, then what the company has, named, with a picture and a colour', async () => {
    get.mockImplementation(mine({ moduleKey: 'fleet', accessible: true }, { moduleKey: 'hr', accessible: false }, { moduleKey: 'not-a-page', accessible: true }))
    const { result } = renderHook(useSubscribedModules, { wrapper })
    await waitFor(() => expect(result.current.modules.map(m => m.label)).toContain('Fleet'))
    expect(result.current.modules.map(m => m.key)).toEqual(['crm', 'catalogue', 'invoicing', 'fleet'])
    expect(result.current.modules[3]).toMatchObject({ route: '/fleet', icon: Car, summary: 'Fleet in one line', tone: { bg: 'var(--hf-sky-soft)', color: 'var(--hf-sky-text-strong)' } })
    expect(result.current.modules[0].label).toBe('Customers')
  })
  it('a module that is no longer sold keeps its name', async () => {
    get.mockImplementation(mine({ moduleKey: 'insurance', accessible: true, shortName: 'Insurance', icon: 'ShieldCheck', colour: 'SUCCESS' }))
    const { result } = renderHook(useSubscribedModules, { wrapper })
    await waitFor(() => expect(result.current.modules.some(m => m.label === 'Insurance')).toBe(true))
  })
  it('shows no made-up name while the names are read, and the menu still works when they cannot be', async () => {
    get.mockImplementation((url: string) => url.endsWith('/mine') ? Promise.resolve({ data: [{ moduleKey: 'supply_chain', accessible: true }] }) : Promise.reject(new Error('down')))
    const { result } = renderHook(useSubscribedModules, { wrapper })
    expect(result.current).toEqual({ modules: [], isLoading: true })
    await waitFor(() => expect(result.current.modules.map(m => m.label)).toContain('Supply chain'))
  })
  it('falls back for an unknown icon, colour or category', () => {
    expect(moduleIcon('NoSuchIcon')).toBe(Package); expect(moduleIcon(null)).toBe(Package); expect(moduleTone('PLAID').bg).toBe('var(--hf-surface-sunken)')
    expect(categoryLabel('PROFESSIONAL')).toBe('Professional services'); expect(categoryLabel('NEW_THING')).toBe('New thing'); expect(readable('internal-audit')).toBe('Internal audit')
  })
})
