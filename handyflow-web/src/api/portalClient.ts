// src/api/portalClient.ts — the one way the portal pages talk to the server.
//
// Its own axios instances, never the staff client: a portal request carries the portal token and nothing else. There is nothing to renew: the server gives one
// token for seven days, and refuses it earlier when the password was changed or the login was switched off.
import axios, { type AxiosInstance } from 'axios'
import { usePortalAuthStore } from '../store/portalAuth.store'
import { door, type Door } from '../pages/portal/doors'

const BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080'

/** Signing in, taking up an invitation and resetting a password: a refusal there belongs on the page itself. */
const PUBLIC = /\/portal\/(?:\w+\/)?auth\/|\/portal\/account\//

/**
 * Whether the answer means "you are not signed in". The server refuses a dead token with 401, or with a 403 that has no error code. A 403 with a code (NO_ACCESS,
 * LEASE_ENDED, INVITE_EMAIL_MISMATCH and so on) is about one record, and the person stays signed in.
 */
export function signedOutBy(error: { response?: { status?: number; data?: unknown }; config?: { url?: string } }): boolean {
  if (PUBLIC.test(error.config?.url ?? '')) return false
  const status = error.response?.status
  const code = (error.response?.data as { errorCode?: string } | undefined)?.errorCode
  return status === 401 || (status === 403 && !code && !(error.response?.data instanceof Blob))
}

const leave = (to: string) => { window.location.href = to }

/** `which` names the portal, for the sign-in page to go back to. Two portals that share an API give a function of the address. */
export function portalClient(which: string | ((url: string) => string)): AxiosInstance {
  const client = axios.create({ baseURL: BASE_URL, headers: { 'Content-Type': 'application/json' } })
  client.interceptors.request.use(config => {
    const token = usePortalAuthStore.getState().token
    if (token) config.headers.Authorization = `Bearer ${token}`
    // With the JSON type set, axios would turn a file upload into JSON.
    if (typeof FormData !== 'undefined' && config.data instanceof FormData) config.headers.delete('Content-Type')
    return config
  })
  client.interceptors.response.use(response => {
    const body = response.data
    if (body && typeof body === 'object' && !(body instanceof Blob)) {
      if ('data' in body) return { ...response, data: body.data }
      // An answer without content leaves `data` out.
      if (typeof body.success === 'boolean' && typeof body.timestamp === 'string') return { ...response, data: null }
    }
    return response
  }, error => {
    if (signedOutBy(error) && usePortalAuthStore.getState().token) {
      const d: Door = door(typeof which === 'string' ? which : which(error.config?.url ?? ''))
      usePortalAuthStore.getState().logout()
      const here = window.location.pathname + window.location.search
      leave(`${d.login}?ended=1&next=${encodeURIComponent(here)}`)
    }
    return Promise.reject(error)
  })
  return client
}

/** For the pages around signing in, which are the same for every portal. */
export const portalAccountClient = portalClient('accountant')

/** The server's own words where it has them; the staff helper would call a wrong password an expired session. */
export function portalError(e: unknown, fallback = 'Something went wrong. Please try again.'): string {
  const r = (e as { response?: { status?: number; data?: { message?: string } } })?.response
  if (!r) return "We can't reach the server. Check your connection and try again."
  if (r.status === 429) return 'Too many tries. Please wait a while and try again.'
  if (r.status && r.status >= 500) return 'The server had a problem. Please try again.'
  return r.data?.message || fallback
}

/** Saves a file the person may download. */
export async function portalSave(client: AxiosInstance, path: string, name: string): Promise<void> {
  const r = await client.get(path, { responseType: 'blob' })
  const url = URL.createObjectURL(r.data as Blob)
  const a = document.createElement('a')
  a.href = url; a.download = name
  document.body.appendChild(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10_000)
}
