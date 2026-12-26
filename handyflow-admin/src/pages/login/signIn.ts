// src/pages/login/signIn.ts — the steps of an admin sign-in, matching AdminLoginResponse.state on the server.
import { authApi } from '../../api/client'
import type { AdminUser } from '../../store/auth'

export type SignInStep =
  | { step: 'totp' | 'setup' | 'newPassword'; token: string }
  | { step: 'done'; user: AdminUser }

interface StepAnswer extends AdminUser { state: string }

/** Where the server's answer leads. The token of an unfinished step is only ever handed back to the next step, never stored. */
export function nextStep(d: StepAnswer): SignInStep {
  switch (d.state) {
    case 'TOTP_REQUIRED':            return { step: 'totp', token: d.token }
    case 'TOTP_SETUP_REQUIRED':      return { step: 'setup', token: d.token }
    case 'PASSWORD_CHANGE_REQUIRED': return { step: 'newPassword', token: d.token }
    case 'AUTHENTICATED':
      return { step: 'done', user: { adminId: d.adminId, email: d.email, fullName: d.fullName, role: d.role,
        token: d.token, expiresAt: d.expiresAt, authorities: d.authorities ?? [] } }
    default: throw new Error('The server gave an answer this page does not know. Reload and try again.')
  }
}

const bearer = (token: string) => ({ headers: { Authorization: `Bearer ${token}` } })

export const signIn = {
  password: async (email: string, password: string) =>
    nextStep((await authApi.post('/login', { email, password })).data.data),
  code: async (token: string, code: string) =>
    nextStep((await authApi.post('/verify-totp', { partialToken: token, code })).data.data),
  startSetup: async (token: string): Promise<{ secret: string; otpAuthUri: string }> =>
    (await authApi.post('/totp/setup', null, bearer(token))).data.data,
  confirmSetup: async (token: string, code: string) =>
    nextStep((await authApi.post('/totp/confirm', { code }, bearer(token))).data.data),
  newPassword: async (token: string, newPassword: string) =>
    nextStep((await authApi.post('/password', { newPassword }, bearer(token))).data.data),
}
