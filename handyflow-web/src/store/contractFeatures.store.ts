// Which optional Contracting features are switched off for the company, for navigation only. Set by ContractingPage after it loads
// them; empty means "none known", in which case nothing is hidden. The server enforces the switches regardless.
import { create } from 'zustand'

interface ContractFeatureNavState {
  off: string[]
  setOff: (off: string[]) => void
}

const NONE: string[] = []

export const useContractFeatureNavStore = create<ContractFeatureNavState>(set => ({
  off: NONE,
  setOff: off => set({ off }),
}))
