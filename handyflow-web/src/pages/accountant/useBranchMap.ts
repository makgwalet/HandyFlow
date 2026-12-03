// src/pages/accountant/useBranchMap.ts
// Which branch each visible client is in, for filters and labels. Same query key as the Branches screen.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

export interface BranchInfo { id: string; name: string; code?: string | null }

export function useBranchMap() {
  const { data } = useQuery<any>({
    queryKey: ["acc-branches"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/accountant/branches"); return r.data?.data ?? r.data ?? { branches: [], clientsWithoutBranch: 0 } },
  })
  const branches: any[] = data?.branches ?? []
  const byClient = new Map<string, BranchInfo>()
  for (const b of branches) for (const m of b.members ?? []) byClient.set(m.clientId, { id: b.id, name: b.name, code: b.code })
  return { branches: branches as BranchInfo[], byClient }
}
