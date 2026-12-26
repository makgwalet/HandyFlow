// Every request the Budgets screen makes. The server decides who may see or change what, so nothing here filters.
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAgToastMutation } from "./agMutation"
import type { BudgetDetail, BudgetSummary } from "./agBudgets.logic"

const BASE = "/api/v1/agriculture"

export const budgetKeys = {
  list: (farmId: string) => ["ag", "budgets", farmId] as const,
  one: (id: string) => ["ag", "budget", id] as const,
}

export function useBudgets(farmId: string, enabled: boolean) {
  return useQuery<BudgetSummary[]>({
    queryKey: budgetKeys.list(farmId), enabled: enabled && !!farmId,
    queryFn: async () => ((await apiClient.get(`${BASE}/farms/${farmId}/budgets`)).data ?? []) as BudgetSummary[],
  })
}

export function useBudget(id: string | null) {
  return useQuery<BudgetDetail>({ queryKey: budgetKeys.one(id ?? ""), enabled: !!id, queryFn: async () => (await apiClient.get(`${BASE}/budgets/${id}`)).data as BudgetDetail })
}

/** A change to a budget: refresh the list and, when it is one budget, that budget. */
export function useBudgetAction<V = void>(farmId: string, id: string | null, run: (v: V) => Promise<unknown>) {
  const qc = useQueryClient()
  return useAgToastMutation({
    mutationFn: run,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: budgetKeys.list(farmId) })
      if (id) void qc.invalidateQueries({ queryKey: budgetKeys.one(id) })
    },
  })
}

export const budgetApi = {
  create: (farmId: string, body: { seasonId?: string; periodStart?: string; periodEnd?: string; name: string; notes?: string }) => apiClient.post(`${BASE}/farms/${farmId}/budgets`, body),
  saveLines: (id: string, body: { name: string; notes?: string; lines: { enterpriseId: string | null; category: string; amount: number }[] }) =>
    apiClient.put(`${BASE}/budgets/${id}/lines`, body),
  approve: (id: string) => apiClient.post(`${BASE}/budgets/${id}/approve`),
  revise: (id: string) => apiClient.post(`${BASE}/budgets/${id}/revise`),
  remove: (id: string) => apiClient.delete(`${BASE}/budgets/${id}`),
}
