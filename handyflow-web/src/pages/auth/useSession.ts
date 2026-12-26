// src/pages/auth/useSession.ts — what happens after the server gave a session, wherever it came from.
import { useNavigate } from 'react-router-dom'
import { fetchMyAccess } from '../../hooks/useMyAccess'
import { useAuthStore } from '../../store/auth.store'
import type { AuthResponse } from '../../types/auth.types'

export function useStartSession() {
  const navigate = useNavigate()
  const { setAuth } = useAuthStore()
  return async (s: AuthResponse) => {
    setAuth(s.accessToken, { userId: s.userId, tenantId: s.tenantId, email: s.email, firstName: s.firstName, lastName: s.lastName, permissions: s.permissions })
    // A suspended or cancelled company goes straight to the lock screen, so that nobody sees half a dashboard first.
    // With the read-only stages switched on, such a company may still look at its records.
    const unpaid = s.subscriptionStatus === 'SUSPENDED' || s.subscriptionStatus === 'CANCELLED'
    const locked = unpaid && (await fetchMyAccess().then(a => a.accountAccess, () => 'NONE')) === 'NONE'
    navigate(locked ? '/account-locked' : '/dashboard')
  }
}
