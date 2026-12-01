// src/pages/compliancetender/preference.api.ts
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import type { PreferenceBody } from "./preference.logic"

export interface PreferencePoints {
  applies: boolean; system: string | null; pricePoints: number; preferencePoints: number; totalPoints: number
  maxPricePoints: number; maxPreferencePoints: number; note: string | null
}

const unwrap = <T,>(r: { data: { data?: T } & T }): T => (r.data?.data ?? r.data) as T

export function useCalculatePreference() {
  return useMutation({
    mutationFn: async (body: PreferenceBody) => unwrap<PreferencePoints>(await apiClient.post("/api/v1/compliance/preference-points", body)),
  })
}
