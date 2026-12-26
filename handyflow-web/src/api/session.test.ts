import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, type InternalAxiosRequestConfig } from 'axios'

const user = { userId: 'u1', tenantId: 't1', email: 'a@b.co.za', firstName: 'Thandi', lastName: 'M', permissions: ['HR_READ'] }
const answer = (over = {}) => ({ accessToken: 'new', ...user, ...over })
const tick = () => new Promise(r => setTimeout(r, 0))

/** What the server does with a request for a new token. */
let server: (c: InternalAxiosRequestConfig) => Promise<unknown>
let asked = 0
const refused = (c: InternalAxiosRequestConfig, status: number, data: unknown = {}) => new AxiosError(String(status), 'ERR', c, null, { status, data, statusText: '', headers: {}, config: c } as never)

/** The other tabs. */
class Channel {
  static all: Channel[] = []
  onmessage: ((e: MessageEvent) => void) | null = null
  constructor() { Channel.all.push(this) }
  postMessage(data: unknown) { for (const c of Channel.all) if (c !== this) c.onmessage?.({ data } as MessageEvent) }
}

/** The modules afresh, as a page that has just loaded. */
async function load(stored: unknown = { state: { user }, version: 1 }) {
  vi.resetModules()
  if (stored) localStorage.setItem('handyflow-auth', JSON.stringify(stored))
  const axios = (await import('axios')).default
  axios.defaults.adapter = async c => { if (c.url?.endsWith('/auth/refresh')) asked++; const data = await server(c); return { data: { success: true, data, timestamp: 'x' }, status: 200, statusText: '', headers: {}, config: c } }
  const session = await import('./session'), { useAuthStore } = await import('../store/auth.store'), { apiClient } = await import('./client')
  return { ...session, store: useAuthStore, api: apiClient }
}

beforeEach(() => {
  localStorage.clear(); sessionStorage.clear(); asked = 0; Channel.all = []
  server = async () => answer()
  vi.stubGlobal('BroadcastChannel', Channel)
  vi.stubGlobal('fetch', vi.fn(async () => new Response()))
})
afterEach(() => vi.unstubAllGlobals())

describe('the access token', () => {
  it('is never written to storage, and the one an older version left there is wiped', async () => {
    const { store, startSession } = await load({ state: { token: 'old-secret', user, isAuthenticated: true }, version: 0 })
    expect(store.getState()).toMatchObject({ token: null, user, isAuthenticated: true })
    expect(localStorage.getItem('handyflow-auth')).not.toContain('old-secret')
    startSession()
    await vi.waitFor(() => expect(store.getState().token).toBe('new'))
    for (const s of [localStorage, sessionStorage]) for (let i = 0; i < s.length; i++) expect(s.getItem(s.key(i)!)).not.toContain('"new"')
  })

  it('is waited for by the first requests of a page, which share one renewal', async () => {
    const sent: unknown[] = []
    server = async c => { if (c.url?.endsWith('/auth/refresh')) { await tick(); return answer() } sent.push(c.headers.Authorization); return 'ok' }
    const { api, startSession } = await load()
    startSession()
    await Promise.all([api.get('/api/v1/a'), api.get('/api/v1/b'), api.get('/api/v1/c')])
    expect(sent).toEqual(['Bearer new', 'Bearer new', 'Bearer new'])
    expect(asked).toBe(1)
  })

  it('is not asked for by somebody who is not signed in, nor by signing in itself', async () => {
    const { api, startSession } = await load(null)
    startSession()
    await api.get('/api/v1/onboarding/options'); await api.post('/api/v1/auth/sessions')
    expect(asked).toBe(0)
  })
})

describe('a token that ran out', () => {
  const later = async (n: number) => {
    server = async c => { if (c.url?.endsWith('/auth/refresh')) return answer({ accessToken: 'new' + asked }); if (c.headers.Authorization !== 'Bearer new2') throw refused(c, 403); return 'ok' }
    const s = await load(); await s.renewSession()
    return Promise.all(Array.from({ length: n }, () => s.api.get('/api/v1/x')))
  }
  it('is renewed once for all requests that it failed', async () => {
    expect((await later(5)).map(r => r.data)).toEqual(['ok', 'ok', 'ok', 'ok', 'ok'])
    expect(asked).toBe(2)
  })

  it('leaves a real refusal alone after one try', async () => {
    const { api, store, renewSession } = await load()
    await renewSession()
    server = async c => { if (c.url?.endsWith('/auth/refresh')) return answer(); throw refused(c, 403) }
    await expect(api.get('/api/v1/x')).rejects.toMatchObject({ response: { status: 403 } })
    expect(asked).toBe(2)
    expect(store.getState().user).toEqual(user)
  })
})

describe('when it cannot be renewed', () => {
  it('signs out when the server refuses, and keeps the reason for the sign-in page', async () => {
    server = async c => { throw refused(c, 401, { message: 'Your role now needs two-step sign-in.', errorCode: 'MFA_SETUP_REQUIRED' }) }
    const { store, startSession, signedOutReason } = await load()
    startSession()
    await vi.waitFor(() => expect(store.getState()).toMatchObject({ user: null, token: null, isAuthenticated: false }))
    expect(signedOutReason()).toBe('Your role now needs two-step sign-in.')
  })

  it.each([['there is no connection', undefined], ['the server restarts', 503]])('stays signed in when %s, and says what is wrong', async (_, status) => {
    server = async c => { throw status ? refused(c, status) : new AxiosError('Network Error', 'ERR_NETWORK', c) }
    const { store, api } = await load()
    const e = await api.get('/api/v1/fuel/driver/loads').catch(x => x)
    expect(e.response?.status).toBe(status)   // no response is how the driver's screen knows to keep the work on the phone
    expect(store.getState().user).toEqual(user)
  })
})

describe('several tabs', () => {
  const other = () => { const c = new Channel(), heard: unknown[] = []; c.onmessage = e => heard.push(e.data); return { c, heard } }

  it('renew one at a time, and the one that waited takes the new token instead of renewing again', async () => {
    let inside = 0, most = 0
    const locks = { queue: Promise.resolve() as Promise<unknown>, request(_: string, work: () => Promise<unknown>) { const run = this.queue.then(work); this.queue = run.catch(() => {}); return run } }
    vi.stubGlobal('navigator', Object.assign(Object.create(navigator), { locks }))
    server = async () => { inside++; most = Math.max(most, inside); await tick(); inside--; return answer({ accessToken: `n${asked}` }) }
    const a = await load(), b = await load()
    a.startSession(); b.startSession()
    expect(await Promise.all([a.renewSession(), b.renewSession()])).toEqual(['n1', 'n1'])
    expect([asked, most]).toEqual([1, 1])
  })

  it('also take turns where the browser has no locks', async () => {
    const a = await load(), b = await load()
    a.startSession(); b.startSession()
    expect(await Promise.all([a.renewSession(), b.renewSession()])).toEqual(['new', 'new'])
    expect(asked).toBe(1)
    expect(localStorage.getItem('hf-session')).toBeNull()
  })

  it('sign out together', async () => {
    const { heard } = other(), { store, startSession } = await load()
    startSession(); await tick()
    store.getState().logout()
    expect(heard.at(-1)).toEqual({ kind: 'signed-out' })
    const b = await load(), far = new Channel()
    b.startSession(); await tick()
    far.postMessage({ kind: 'signed-out' })
    expect(b.store.getState().user).toBeNull()
  })

  it('start again when somebody else signed in, so that nothing of the first person stays', async () => {
    const { store, startSession, page } = await load(), far = new Channel()
    page.startAgain = vi.fn()
    startSession(); await tick(); await tick(); await new Promise(r => setTimeout(r, 60))
    far.postMessage({ kind: 'session', token: 'theirs', user: { ...user, userId: 'u2', tenantId: 't2' } })
    expect(page.startAgain).toHaveBeenCalledTimes(1)
    expect(store.getState().token).toBeNull()
  })

  it('end a session that was renewed while its owner signed out', async () => {
    let let_go = () => {}
    server = () => new Promise(r => { let_go = () => r(answer()) })
    const { store, renewSession } = await load()
    const renewal = renewSession().catch(e => e as Error)
    await new Promise(r => setTimeout(r, 60))
    store.getState().logout()
    let_go()
    expect(await renewal).toBeInstanceOf(Error)
    expect(store.getState()).toMatchObject({ user: null, token: null })
    expect(fetch).toHaveBeenCalledTimes(2)   // once for the click, once for the cookie that came afterwards
  })
})
