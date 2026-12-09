// The ids of the clients the signed-in person is assigned to. Only used to narrow lists; it grants no access.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { rowsOf } from "./bookkeeping.logic"

export function useMyClients() {
  return useQuery<string[]>({ queryKey: ["bk-my-clients"], retry: false, queryFn: async () => rowsOf<string>(await apiClient.get("/api/v1/bookkeeping/my-clients")) })
}
