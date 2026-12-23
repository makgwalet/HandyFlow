// src/pages/warehousing/WhsePalletsField.tsx
//
// How many pallets arrived on this shipment. Recording it charges nothing by itself: the client needs activity billing on and a price
// for pallets received. Frozen once a pallet charge has been written for the shipment.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_WORK } from "./whsePermissions"
import { btnGhost, btnPrimary, ErrorLine, inputStyle, labelStyle } from "./whseUi"
import { palletsNote, palletsProblem, parsePallets } from "./palletsLogic"

interface Pallets { shipmentId: string; palletsReceived: number | null; charged: boolean }

export default function WhsePalletsField({ shipmentId, cancelled }: { shipmentId: string; cancelled: boolean }) {
  const qc = useQueryClient()
  const can = usePermissions(["WAREHOUSING_RECEIVE", ...WHSE_WORK])
  const url = `/api/v1/warehousing/inbound-shipments/${shipmentId}/pallets`
  const q = useQuery<Pallets>({ queryKey: ["whse-pallets", shipmentId], queryFn: async () => (await apiClient.get(url)).data })
  const [text, setText] = useState<string | null>(null)
  const save = useMutation({
    mutationFn: async (n: number) => apiClient.put(url, { pallets: n }),
    onSuccess: () => { setText(null); qc.invalidateQueries({ queryKey: ["whse-pallets", shipmentId] }) },
  })
  if (q.isLoading || q.isError || !q.data) return null
  const d = q.data
  const editable = can && !cancelled && !d.charged
  const shown = text ?? (d.palletsReceived == null ? "" : String(d.palletsReceived))
  const problem = text != null ? palletsProblem(text) : null
  return (
    <div style={{ margin: "0 0 14px", display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap" }}>
      <div>
        <label style={labelStyle} htmlFor="whse-pallets">Pallets received</label>
        {editable
          ? <input id="whse-pallets" inputMode="numeric" style={{ ...inputStyle, width: 110 }} value={shown} onChange={e => setText(e.target.value)} />
          : <p id="whse-pallets" style={{ fontSize: 13, fontWeight: 700, margin: 0 }}>{d.palletsReceived == null ? "Not recorded" : d.palletsReceived}</p>}
      </div>
      {editable && text != null && (
        <>
          <button type="button" disabled={!!problem || save.isPending} onClick={() => save.mutate(parsePallets(text) as number)} style={{ ...btnPrimary, opacity: problem ? 0.5 : 1 }}>
            {save.isPending ? "Saving…" : "Save"}</button>
          <button type="button" onClick={() => setText(null)} style={btnGhost}>Cancel</button>
        </>
      )}
      <p style={{ fontSize: 11.5, color: problem && text ? "var(--hf-danger-text)" : "var(--hf-text-faint)", margin: 0, flexBasis: "100%" }}>{problem && text ? problem : palletsNote(d.palletsReceived, d.charged)}</p>
      <ErrorLine error={save.error} fallback="Couldn't record the pallets." />
    </div>
  )
}
