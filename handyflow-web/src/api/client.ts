// src/api/client.ts

import axios from 'axios'
import { useAuthStore } from '../store/auth.store'
import { accessToken, renewSession } from './session'
import { toast, useToastStore } from '../store/toast.store'
import { endSupportView, isSupportTab } from '../store/supportView'

const BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080'

export const apiClient = axios.create({
  baseURL: BASE_URL,
  headers: { 'Content-Type': 'application/json' },
  // NEW: required for the httpOnly refresh_token cookie to be sent and
  // received at all. localhost:5173 -> localhost:8080 is cross-origin
  // (different ports), and axios does not attach cookies cross-origin
  // by default no matter what the server's CORS config allows — this
  // flag is the frontend half of that agreement.
  withCredentials: true,
})

// WHY request interceptor?
// Automatically inject JWT token into every request.
// No need to pass token manually in every API call.
// Right after a page load there is no token yet: the request waits for it. Signing in and the like do not.
apiClient.interceptors.request.use(async (config) => {
  const token = config.url?.includes('/api/v1/auth/') ? useAuthStore.getState().token : await accessToken().catch(() => null)   // then the answer to the request itself says what is wrong
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  // The client defaults to a JSON Content-Type. With that header set, axios turns a FormData body into JSON, and the server
  // answers 415 "Content-Type 'application/json' is not supported" (vehicle and driver photos, document uploads).
  // Dropping the header lets the browser send multipart/form-data with its boundary.
  if (typeof FormData !== 'undefined' && config.data instanceof FormData) {
    config.headers.delete('Content-Type')
  }
  return config
})

// ── A new token after 401 or 403, then once more ────────────────────────────
//
// 403 too, not just 401: JwtAuthFilter lets a request with an expired token through without a sign-in, and @PreAuthorize then answers 403. So a 403 is
// either an expired token or a right the person does not have. One renewal tells them apart. session.ts makes sure that only one runs at a time, in this
// tab and in the others, because the server takes a second use of the same refresh cookie for theft and ends every session.

// WHY response interceptor?
// Unwrap the ApiResponse wrapper automatically.
// Every API call gets the data directly, not {success, message, data}
apiClient.interceptors.response.use(
  (response) => {
    // Unwrap our ApiResponse wrapper
    const body = response.data
    if (body && typeof body === 'object') {
      if ('data' in body) {
        return { ...response, data: body.data }
      }
      // ApiResponse<T> is serialised with @JsonInclude(NON_NULL), so when the payload is
      // null the `data` key is OMITTED and the body is just { success, message, timestamp }.
      // Unwrap that to null. Returning the envelope itself would hand callers an object
      // where they expect a string, list or record (e.g. a nullable warning string), and
      // React throws "Objects are not valid as a React child". Recognised strictly: a
      // boolean `success` and a string `timestamp` are present on every ApiResponse.
      if (typeof body.success === 'boolean' && typeof body.timestamp === 'string') {
        return { ...response, data: null }
      }
    }
    return response
  },
  async (error) => {
    const originalRequest = error.config
    const status = error.response?.status

    // FIX: was only checking for 401. Confirmed via real testing this app
    // never actually produces 401 for an invalid/expired access token —
    // JwtAuthFilter has no else branch when isTokenValid() returns false;
    // it silently proceeds with no authentication set at all rather than
    // throwing, and it's @PreAuthorize on each endpoint that ultimately
    // rejects the unauthenticated request, which Spring Security resolves
    // as AccessDeniedException -> 403. The single most common case this
    // entire mechanism exists for — an expired access token — was never
    // triggering the refresh flow at all before this fix.
    //
    // NEW: 402 for account-level lockout — redirects straight to the same
    // AccountLockedPage a fresh login already shows (LoginPage.tsx
    // checks subscriptionStatus at login time), rather than let this
    // surface as a raw error wherever the user happened to be clicking.
    // Confirmed via real testing this was genuinely happening —
    // FeatureGuard.requireModule() correctly throws 402 mid-session for
    // a suspended tenant, but nothing caught it specially.
    //
    // FIX: was matching on message text containing "suspended" — too
    // narrow, confirmed against FeatureGuard.java's actual source.
    // Every 402 it throws is a genuine account-level lockout (SUSPENDED,
    // CANCELLED, or no active subscription at all) — the message-text
    // check was missing the "cancelled" and "expired" cases entirely,
    // since neither contains the word "suspended". The one non-lockout
    // case ("module not included in your plan", which needs an upgrade
    // prompt, not a full lockout) is thrown as 403, not 402 — confirmed
    // directly in the same file. That means matching on the status code
    // alone is both simpler and more complete than the message check it
    // replaces, not a loosening of it.
    //
    // Two 402s are not a lockout: in read-only mode a change is refused but the page stays usable, and after that
    // exports still work. Say so and stay where we are.
    const code = error.response?.data?.errorCode
    // HandyFlow staff in a customer's company: a refusal is final, and nothing is renewed.
    if (isSupportTab()) {
      if (status === 401) endSupportView(error.response?.data?.message ?? 'This support session has ended.')
      return Promise.reject(error)
    }
    if (status === 402 && (code === 'SUBSCRIPTION_READ_ONLY' || code === 'SUBSCRIPTION_RESTRICTED')) {
      const message = error.response?.data?.message ?? 'Your subscription is not paid.'
      if (!useToastStore.getState().toasts.some(t => t.message === message)) toast.info(message)
      return Promise.reject(error)
    }
    if (status === 402) {
      window.location.href = '/account-locked'
      return Promise.reject(error)
    }

    // 403 is genuinely ambiguous in this app though: it also means a
    // properly-authenticated user just lacks a specific permission, and
    // that case must never be treated the same as an auth failure — see
    // the retry-still-403 handling below for how that's kept safe.
    if ((status !== 401 && status !== 403) || !originalRequest) {
      return Promise.reject(error)
    }

    // Already retried this specific request once. If it's STILL 401,
    // the refreshed token was also rejected — a genuine session problem,
    // log out. If it's 403 on the retry specifically, the refresh above
    // already succeeded (that's the only way execution reaches a second
    // pass with _retry set) — meaning the session itself is fine, and
    // this is a real permission denial, not an auth failure. Let it
    // propagate as a normal error instead of logging the user out just
    // because they hit a screen they don't have access to.
    if (originalRequest._retry) {
      if (status === 401) useAuthStore.getState().logout()
      return Promise.reject(error)
    }
    // Nobody is signed in here (a wrong password, a public page): there is nothing to renew.
    if (!useAuthStore.getState().user || originalRequest.url?.includes('/api/v1/auth/')) return Promise.reject(error)
    originalRequest._retry = true

    // Another request, or another tab, may have renewed it since this one was sent.
    const now = useAuthStore.getState().token
    const sent = String(originalRequest.headers?.Authorization ?? '').replace('Bearer ', '')
    let token: string
    try { token = now && now !== sent ? now : await renewSession() } catch (e) {
      // Signed out: ProtectedRoute shows the sign-in page. Anything else, such as no connection, is what went wrong, and not a missing right.
      return Promise.reject(useAuthStore.getState().user ? e : error)
    }
    originalRequest.headers.Authorization = `Bearer ${token}`
    return apiClient(originalRequest)
  }
)
