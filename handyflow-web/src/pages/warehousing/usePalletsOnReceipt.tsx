// src/pages/warehousing/usePalletsOnReceipt.tsx
//
// An optional "Pallets on this delivery" box on the receive form (0967). It shows only while the shipment has no count, no pallet charge,
// is not cancelled, and the person may record one. The receipt is saved first; the count is then sent on its own, and if that second call
// fails the receipt still stands and the Pallets field on the shipment still shows "Not recorded", where it can be entered again.
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_WORK } from "./whsePermissions"
import { inputStyle, labelStyle } from "./whseUi"
import { palletsBoxProblem, palletsToRecord } from "./palletsLogic"

interface Pallets { shipmentId: string; palletsReceived: number | null; charged: boolean }

export function usePalletsOnReceipt(shipmentId: string) {
  const qc = useQueryClient()
  const can = usePermissions(["WAREHOUSING_RECEIVE", ...WHSE_WORK])
  const url = `/api/v1/warehousing/inbound-shipments/${shipmentId}/pallets`
  const q = useQuery<Pallets>({ queryKey: ["whse-pallets", shipmentId], queryFn: async () => (await apiClient.get(url)).data })
  const [text, setText] = useState("")
  const show = can && !!q.data && q.data.palletsReceived == null && !q.data.charged
  const problem = show ? palletsBoxProblem(text) : null
  /** Call after the receipt has been saved. Never throws. */
  const recordAfterReceipt = async () => {
    const n = show ? palletsToRecord(text, q.data?.palletsReceived ?? null, !!q.data?.charged) : null
    if (n == null) return
    try { await apiClient.put(url, { pallets: n }); setText("") } catch { /* the receipt stands; the count can be entered on the shipment */ }
    qc.invalidateQueries({ queryKey: ["whse-pallets", shipmentId] })
  }
  const box = show ? (
    <div style={{ width: 150 }}>
      <label style={labelStyle} htmlFor="whse-receipt-pallets">Pallets on this delivery</label>
      <input id="whse-receipt-pallets" inputMode="numeric" style={{ ...inputStyle, width: "100%" }} value={text} onChange={e => setText(e.target.value)} />
    </div>
  ) : null
  return { box, problem, recordAfterReceipt }
}
