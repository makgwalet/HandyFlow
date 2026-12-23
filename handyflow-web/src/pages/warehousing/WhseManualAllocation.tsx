// src/pages/warehousing/WhseManualAllocation.tsx
//
// Choose which stock fills one order line, instead of the automatic first-expiry-first-out pick. Only while the order is being picked and
// before picking has started; the server says when that is not so. A reason is required and is kept in the audit trail.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { btnGhost, btnPrimary, ErrorLine, fmtQty, inputStyle, labelStyle, Modal } from "./whseUi"
import { allocationProblem, chosenTotal, MAX_REASON, reasonProblem, requestBody, startingQuantities, whyBlocked, type AllocOption } from "./manualAllocationLogic"

interface Options { lineId: string; required: number; canChange: boolean; cannotChangeBecause: string | null; options: AllocOption[] }

export default function WhseManualAllocation({ orderId, lineId, sku, onClose, onDone }: {
  orderId: string; lineId: string; sku: string; onClose: () => void; onDone: () => void
}) {
  const qc = useQueryClient()
  const url = `/api/v1/warehousing/outbound-orders/${orderId}/lines/${lineId}`
  const q = useQuery<Options>({ queryKey: ["whse-allocation-options", lineId], queryFn: async () => (await apiClient.get(`${url}/allocation-options`)).data })
  const [qty, setQty] = useState<Record<string, string> | null>(null)
  const [reason, setReason] = useState("")
  const save = useMutation({
    mutationFn: async (body: ReturnType<typeof requestBody>) => apiClient.post(`${url}/manual-allocation`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["whse-allocation-options", lineId] }); onDone(); onClose() },
  })

  const data = q.data
  const current = qty ?? (data ? startingQuantities(data.options) : {})
  const problem = data ? allocationProblem(data.options, current, data.required) : null
  const rProblem = reasonProblem(reason)
  const canSend = !!data && data.canChange && !problem && !rProblem && !save.isPending

  return (
    <Modal title={`Choose stock for ${sku}`} onClose={onClose} width={760}>
      {q.isLoading && <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>}
      {q.isError && <ErrorLine error={q.error} fallback="Couldn't load the stock for this line." />}
      {data && (
        <>
          {!data.canChange && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{data.cannotChangeBecause ?? "This line can't be changed now."}</p>}
          <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>
            This line must ship <strong>{fmtQty(data.required)}</strong>. Stock is listed first expiry first. Your choice replaces the automatic one.
          </p>
          <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, overflow: "hidden" }}>
            {data.options.length === 0 && <p style={{ padding: 12, margin: 0, fontSize: 13 }}>No stock of this item is held for this client.</p>}
            {data.options.map((o, i) => {
              const why = whyBlocked(o.blockedBecause)
              return (
                <label key={o.inventoryId} style={{ display: "flex", gap: 10, alignItems: "center", padding: "8px 12px", fontSize: 12.5, opacity: why ? 0.55 : 1,
                  borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)" }}>
                  <span style={{ flex: 1 }}>
                    <strong>{o.locationCode}</strong>{o.lotNumber ? ` · lot ${o.lotNumber}` : ""}{o.expiryDate ? ` · exp ${o.expiryDate}` : ""}
                    <span style={{ color: "var(--hf-text-faint)" }}> · {fmtQty(o.availableForLine)} free{why ? ` · ${why}` : ""}</span>
                  </span>
                  <input aria-label={`Quantity from ${o.locationCode}`} inputMode="decimal" disabled={!!why || !data.canChange || save.isPending}
                    value={current[o.inventoryId] ?? ""} placeholder="0" onChange={e => setQty({ ...current, [o.inventoryId]: e.target.value })}
                    style={{ ...inputStyle, width: 90 }} />
                </label>
              )
            })}
          </div>
          <p style={{ fontSize: 12.5, margin: "8px 0", color: problem ? "var(--hf-danger-text)" : "var(--hf-text-muted)" }}>
            Chosen {fmtQty(chosenTotal(data.options, current))} of {fmtQty(data.required)}{problem ? ` · ${problem}` : ""}
          </p>
          <label style={labelStyle} htmlFor="alloc-reason">Reason (kept in the audit trail)</label>
          <textarea id="alloc-reason" rows={2} maxLength={MAX_REASON} value={reason} onChange={e => setReason(e.target.value)} disabled={!data.canChange}
            style={{ ...inputStyle, width: "100%", resize: "vertical" }} />
          {save.isError && <ErrorLine error={save.error} fallback="Couldn't save the choice." />}
          <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 12 }}>
            <button type="button" onClick={onClose} style={btnGhost}>Cancel</button>
            <button type="button" disabled={!canSend} onClick={() => save.mutate(requestBody(data.options, current, reason))}
              style={{ ...btnPrimary, opacity: canSend ? 1 : 0.5 }}>{save.isPending ? "Saving…" : "Use this stock"}</button>
          </div>
        </>
      )}
    </Modal>
  )
}
