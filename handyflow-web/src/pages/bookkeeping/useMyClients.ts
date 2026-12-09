// The ids of the clients the signed-in person is assigned to. Only used to narrow lists; it grants no access.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { rowsOf } from "./bookkeeping.logic"

export function useMyClients() {
  return useQuery<string[]>({ queryKey: ["bk-my-clients"], retry: false, queryFn: async () => rowsOf<string>(await apiClient.get("/api/v1/bookkeeping/my-clients")) })
}

const MINE_KEY = "hf-bk-only-my-clients"

/** Reads the remembered tick. Storage can be missing, full or blocked, so any failure just means "off". */
export function readMineOnly(storage?: Pick<Storage, "getItem"> | null): boolean {
  try { return (storage ?? window.localStorage).getItem(MINE_KEY) === "1" } catch { return false }
}

export function writeMineOnly(on: boolean, storage?: Pick<Storage, "setItem" | "removeItem"> | null): void {
  try { const s = storage ?? window.localStorage; if (on) s.setItem(MINE_KEY, "1"); else s.removeItem(MINE_KEY) } catch { /* a convenience only; ignore */ }
}

/** The "Only my clients" tick, remembered in this browser and shared by the client list and the work queue. Default off. */
export function useMineOnly(): [boolean, (on: boolean) => void] {
  const [on, setOn] = useState(() => readMineOnly())
  return [on, (v: boolean) => { setOn(v); writeMineOnly(v) }]
}
