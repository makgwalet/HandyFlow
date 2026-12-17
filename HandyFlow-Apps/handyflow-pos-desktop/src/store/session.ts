import { create } from 'zustand'

export interface User { userId: string; email: string; name: string; permissions: string[] }

interface Store {
  user: User | null
  /** The access token lives in memory only: it is never written to disk. */
  token: string | null
  /** Locked: the screen is hidden and input stopped, but the sign-in (and what is on screen) is kept. */
  locked: boolean
  lock: () => void
  /** Unlock with a fresh token for the same user. */
  unlock: (token: string) => void
  signIn: (user: User, token: string) => void
  signOut: () => void
  can: (permission: string) => boolean
}

export const useSession = create<Store>((set, get) => ({
  user: null, token: null, locked: false,
  lock: () => { if (get().user) set({ locked: true }) },
  unlock: (token) => set({ locked: false, token }),
  signIn: (user, token) => set({ user, token, locked: false }),
  signOut: () => set({ user: null, token: null, locked: false }),
  can: (p) => !!get().user?.permissions.includes(p),
}))
