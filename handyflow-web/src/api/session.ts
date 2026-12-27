// src/api/session.ts — the session of this browser.
//
// The access token lives in memory only: a script that got into the page cannot read it from storage, and it is gone when the tab closes. The browser keeps the
// refresh cookie, which no script can read. So a page that loads, or a token that ran out, asks the server for a new one here, and nowhere else.
//
// The cookie is swapped at every renewal and is shared by all tabs. Two tabs renewing at the same moment would both show the old cookie, which the server takes for
// theft and answers by ending every session. So one tab renews at a time, and tells the others.
import axios from 'axios'
import { useAuthStore } from '../store/auth.store'
import { isSupportTab } from '../store/supportView'
import type { User } from '../types/auth.types'

const LOCK = 'hf-session'
const SIGNED_OUT_BECAUSE = 'hf-signed-out-because'

interface Renewed extends User { accessToken: string }
type Message = { kind: 'session'; token: string; user: User } | { kind: 'signed-out' }

const http = axios.create({ baseURL: import.meta.env.VITE_API_URL || 'http://localhost:8080', withCredentials: true, timeout: 20_000 })

let renewing: Promise<string> | null = null
let channel: BroadcastChannel | null = null
let fromAnotherTab = false

/** A new access token. Everyone in this tab who asks while one is on its way gets that one. */
export function renewSession(): Promise<string> {
  if (isSupportTab()) return Promise.reject(new Error('A support session is not renewed'))   // the cookie belongs to somebody else's sign-in
  renewing ??= oneTabAtATime(renew).finally(() => { renewing = null })
  return renewing
}

/** The token for a request: the one there is, or a new one when this tab has none yet. Null for someone who is not signed in. */
export async function accessToken(): Promise<string | null> {
  const { token, user } = useAuthStore.getState()
  return token ?? (user ? renewSession() : null)
}

async function renew(tokenBefore: string | null): Promise<string> {
  const before = useAuthStore.getState()
  // Another tab did it while this one waited for its turn.
  if (before.token && before.token !== tokenBefore) return before.token
  let answer: Renewed
  try {
    const body = (await http.post('/api/v1/auth/refresh')).data
    answer = body?.data ?? body
  } catch (e) {
    // Only a refusal ends the session. Without a connection, or while the server restarts, the person stays signed in and can try again.
    const status = axios.isAxiosError(e) ? e.response?.status : undefined
    if (status === 401 || status === 403) endSession(axios.isAxiosError(e) ? e.response?.data : undefined)
    throw e
  }
  const now = useAuthStore.getState()
  if (before.user && !now.user) {
    // Signed out while the answer was on its way: the cookie that came with it must not live on.
    now.logout()
    throw new Error('Signed out')
  }
  const { accessToken: token, userId, tenantId, email, firstName, lastName, permissions } = answer
  const user: User = { ...now.user, userId, tenantId, email, firstName, lastName, permissions }
  if (now.user && isSomeoneElse(now.user, user)) return startAsSomeoneElse(user)
  now.setAuth(token, user)
  return token
}

/** Signs out here and in the other tabs. What the server said is shown on the sign-in page. */
function endSession(said: { message?: string; errorCode?: string } | undefined) {
  const { user, logout } = useAuthStore.getState()
  if (!user) return
  if (said?.message && said.errorCode !== 'NO_REFRESH_TOKEN') { try { sessionStorage.setItem(SIGNED_OUT_BECAUSE, said.message) } catch { /* the page then says nothing */ } }
  logout()
}

/** Why the last session ended. The sign-in page shows it once and then forgets it. */
export const signedOutReason = (): string | null => { try { return sessionStorage.getItem(SIGNED_OUT_BECAUSE) } catch { return null } }
export const forgetSignedOutReason = () => { try { sessionStorage.removeItem(SIGNED_OUT_BECAUSE) } catch { /* it was never kept */ } }

const isSomeoneElse = (a: User, b: User) => a.userId !== b.userId || a.tenantId !== b.tenantId

/** Somebody signed in to another account in another tab, and the cookie is theirs. Nothing of the first person may stay on this page, so it starts again. */
export const page = { startAgain: () => window.location.assign('/dashboard') }
function startAsSomeoneElse(user: User): Promise<never> {
  useAuthStore.setState({ token: null, user, isAuthenticated: true })
  page.startAgain()
  return new Promise(() => { /* the page is on its way out */ })
}

/** Called once when the app starts: gets the token for a person who was signed in, and keeps the tabs in step. */
export function startSession() {
  if (typeof BroadcastChannel !== 'undefined' && !channel) {
    channel = new BroadcastChannel(LOCK)
    channel.onmessage = (e: MessageEvent<Message>) => hear(e.data)
    useAuthStore.subscribe((now, before) => {
      if (fromAnotherTab) return
      if (before.user && !now.user) tell({ kind: 'signed-out' })
      else if (now.user && now.token && now.token !== before.token) tell({ kind: 'session', token: now.token, user: now.user })
    })
  }
  if (useAuthStore.getState().user) renewSession().catch(() => { /* signed out, or no connection: the page says so when it asks for something */ })
}

const tell = (m: Message) => channel?.postMessage(m)

function hear(m: Message) {
  const mine = useAuthStore.getState().user
  if (m.kind === 'session' && mine && isSomeoneElse(mine, m.user)) { void startAsSomeoneElse(m.user); return }
  fromAnotherTab = true
  try {
    if (m.kind === 'session') useAuthStore.getState().setAuth(m.token, m.user)
    else useAuthStore.setState({ token: null, user: null, isAuthenticated: false })
  } finally { fromAnotherTab = false }
}

// ── One tab at a time ────────────────────────────────────────────────────────────────────────────────────────────────

const LEASE_MS = 25_000   // longer than the request may take
const wait = (ms: number) => new Promise(r => setTimeout(r, ms))

async function oneTabAtATime(work: (tokenBefore: string | null) => Promise<string>): Promise<string> {
  const before = useAuthStore.getState().token
  if (typeof navigator !== 'undefined' && navigator.locks) return navigator.locks.request(LOCK, () => work(before))
  // Browsers offer locks on https and localhost only. Elsewhere: a note in storage with a time on it, so that a closed tab does not block the others.
  const me = Math.random().toString(36).slice(2)
  const read = () => { try { return JSON.parse(localStorage.getItem(LOCK) ?? 'null') as { by: string; until: number } | null } catch { return null } }
  for (let tries = 0; tries < 250; tries++) {
    const held = read()
    if (!held || held.until < Date.now()) {
      try { localStorage.setItem(LOCK, JSON.stringify({ by: me, until: Date.now() + LEASE_MS })) } catch { break }
      await wait(30)   // two tabs may write at the same time; the last one has it
      if (read()?.by === me) break
    }
    await wait(100)
  }
  try { return await work(before) } finally { if (read()?.by === me) localStorage.removeItem(LOCK) }
}
