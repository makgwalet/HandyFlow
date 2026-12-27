// src/store/supportView.ts — HandyFlow staff looking at a customer's company, opened from the admin console.
//
// It lives in this tab only. The person may be signed in to a company of their own in another tab, so nothing of it is saved in this browser, no other tab hears of it,
// and the refresh cookie, which belongs to that other sign-in, is neither used nor ended. When the page is loaded again the view is over: a new link comes from the console.
import { create } from 'zustand'
import { useAuthStore } from './auth.store'

export interface SupportView { token: string; session: string; tenantId: string; company: string; staff: string; until: string; modules: string[]; hidden: string[]; permissions: string[] }

interface State { view: SupportView | null; /** Why it is over. */ over: string | null }
export const useSupportView = create<State>(() => ({ view: null, over: null }))

export const SUPPORT_PATH = '/support-view'
const MARK = 'hf-support-view'
const nowhere = { getItem: () => null, setItem: () => { /* nothing of it is kept */ }, removeItem: () => { /* the other sign-in stays */ } }

/** This tab has shown a customer's company since it was opened. */
export const isSupportTab = () => { const s = useSupportView.getState(); return !!s.view || !!s.over }

export function beginSupportView(view: SupportView) {
  try { sessionStorage.setItem(MARK, '1') } catch { /* then a reload shows the sign-in page */ }
  useAuthStore.persist.setOptions({ storage: nowhere })
  useSupportView.setState({ view, over: null })
  useAuthStore.setState({
    token: view.token, isAuthenticated: true, logout: () => endSupportView('You closed the session.'),
    user: { userId: 'support', tenantId: view.tenantId, email: view.staff, firstName: 'HandyFlow', lastName: 'support', permissions: view.permissions },
  })
}

export function endSupportView(over: string) {
  if (!useSupportView.getState().view) return
  useSupportView.setState({ view: null, over })
  useAuthStore.setState({ token: null, user: null, isAuthenticated: false })
}

/** For the start of the app. True when this tab must not take up the sign-in of the browser. */
export function supportTabStarts(where: { pathname: string; replace: (to: string) => void } = window.location): boolean {
  if (where.pathname === SUPPORT_PATH) return true
  let was = false
  try { was = sessionStorage.getItem(MARK) === '1' } catch { /* no storage, no mark */ }
  if (was) where.replace(SUPPORT_PATH)
  return was
}
