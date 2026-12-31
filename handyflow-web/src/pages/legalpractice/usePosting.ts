import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { BASE } from "./lookups"
import type { Posting } from "./legal.logic"

/** How the firm's ledger follows its invoices, and the bank accounts a payment can go to. */
export const usePosting = (enabled: boolean) => useQuery({ queryKey: ["lp-posting"], enabled, queryFn: async () => (await apiClient.get(`${BASE}/posting`)).data as Posting })
