import { create } from 'zustand'

export interface User { userId: string; email: string; name: string; permissions: string[] }

interface Store {
  user: User | null
  /** The access token lives in memory only: it is never written to disk. */
  token: string | null
  signIn: (user: User, token: string) => void
  signOut: () => void
  can: (permission: string) => boolean
}

export const useSession = create<Store>((set, get) => ({
  user: null, token: null,
  signIn: (user, token) => set({ user, token }),
  signOut: () => set({ user: null, token: null }),
  can: (p) => !!get().user?.permissions.includes(p),
}))
