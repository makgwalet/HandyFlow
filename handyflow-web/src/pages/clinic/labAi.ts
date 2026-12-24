// Practice switch for AI help with lab results (server patch 0994). Off unless a practice administrator turns it on.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

export const LAB_AI_KEY = ["clinic-ai-settings"]
export const LAB_AI_URL = "/api/v1/clinic/ai-settings"

export const LAB_AI_SENT = "the lab name, the time the sample was taken and the result values"
export const LAB_AI_NOT_SENT = "the patient's name, ID number or contact details, or the name of the uploaded file"
export const LAB_AI_OFF_TEXT = "AI help with lab results is switched off for this practice. A practice administrator can switch it on under Practice setup."

export interface LabAiSettings { labAiEnabled: boolean }

/** `enabled` is true only once the server has said so; while loading, and when the user may not see the setting, it is false. */
export function useLabAiEnabled(): { enabled: boolean; loading: boolean } {
  const q = useQuery<LabAiSettings>({ queryKey: LAB_AI_KEY, retry: false, queryFn: async () => { const r: any = await apiClient.get(LAB_AI_URL); return r.data?.data ?? r.data } })
  return { enabled: q.data?.labAiEnabled === true, loading: q.isLoading }
}
