// src/pages/accountant/useGroupMap.ts
// Which client group each visible client is in, for filters and labels. Same query key as the Client groups screen.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

export interface GroupInfo { id: string; name: string }

export function useGroupMap() {
  const { data: groups = [] } = useQuery<any[]>({
    queryKey: ["acc-groups"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/accountant/client-groups"); return r.data?.data ?? r.data ?? [] },
  })
  const byClient = new Map<string, GroupInfo>()
  for (const g of groups) for (const m of g.members ?? []) byClient.set(m.clientId, { id: g.id, name: g.name })
  return { groups: groups as { id: string; name: string }[], byClient }
}
