import axios from 'axios'
import { useSession } from '../store/session'
import { useSettings } from '../store/settings'

export const api = axios.create({ headers: { 'Content-Type': 'application/json' }, timeout: 20000 })

api.interceptors.request.use((config) => {
  config.baseURL = useSettings.getState().settings.serverUrl.replace(/\/+$/, '')
  const token = useSession.getState().token
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

/** A sign-in that has run out. The till keeps its unsent sales; the cashier signs in again and sending carries on. */
api.interceptors.response.use((r) => r, (err) => {
  const s = err?.response?.status
  if (s === 401 && useSession.getState().token) window.dispatchEvent(new CustomEvent('pos:session-expired'))
  return Promise.reject(err)
})

/** The server wraps most answers as { data }, some do not. */
export function unwrap<T>(r: { data?: unknown }): T {
  const d = r.data as { data?: unknown } | undefined
  return ((d && typeof d === 'object' && 'data' in d ? d.data : d) as T)
}

export function errorText(e: unknown, fallback = 'That did not work. Try again.'): string {
  const x = e as { response?: { data?: { message?: string } }; message?: string; code?: string } | null
  if (x?.response?.data?.message) return x.response.data.message
  if (x && !x.response) return 'Cannot reach the server. Check the connection.'
  return fallback
}
