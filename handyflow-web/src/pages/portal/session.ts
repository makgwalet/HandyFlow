// src/pages/portal/session.ts — which portal this is, signing out of it, and the way back to its list.
import { useLocation, useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { usePortalAuthStore } from '../../store/portalAuth.store'
import { door, doorAt, type Door } from './doors'

export const useDoorHere = (): Door => doorAt(useLocation().pathname) ?? door('accountant')

/** Forgets what was read for this person too, so that the next one on this computer sees nothing of it. */
export function usePortalSignOut() {
  const d = useDoorHere(), navigate = useNavigate(), logout = usePortalAuthStore(s => s.logout), queries = useQueryClient()
  return () => { logout(); queries.clear(); navigate(d.login, { replace: true }) }
}

/** Goes with the address when a client was chosen from a list. */
export const CHOSEN = { chosen: true }
/** The way back to the list, for someone who came from it. Somebody with one client went past the list, and would only be sent here again. */
export function useBack(list: string, label = 'All accounts') {
  const { state } = useLocation()
  return (state as typeof CHOSEN | null)?.chosen ? { label, to: list } : undefined
}
