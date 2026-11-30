// src/pages/catalogue/BarcodesTab.tsx — extra barcodes for one item (case, inner pack, supplier). The till finds the item with any of them.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ErrorBanner } from "./CatalogueKit"
import { inp, linkBtn, primaryBtn } from "./catalogue.styles"
import { barcodeProblem, errorMessage, type ItemBarcode } from "./catalogue.logic"

const inner = <T,>(r: { data: unknown }): T => { const d = r.data as { data?: T } | null; return (d && typeof d === "object" && "data" in d ? d.data : r.data) as T }

export default function BarcodesTab({ itemId, canWrite }: { itemId: string; canWrite: boolean }) {
  const qc = useQueryClient()
  const key = ["catalogue", "barcodes", itemId]
  const [code, setCode] = useState("")
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  const list = useQuery<ItemBarcode[]>({ queryKey: key, queryFn: async () => inner<ItemBarcode[]>(await apiClient.get(`/api/v1/catalogue/items/${itemId}/barcodes`)) ?? [] })
  const add = useMutation({
    mutationFn: async (generate: boolean) => apiClient.post(`/api/v1/catalogue/items/${itemId}/barcodes`, { barcode: generate ? undefined : code.trim(), note: note.trim() || undefined, generate }),
    onSuccess: () => { setCode(""); setNote(""); setError(""); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["catalogue", "history", itemId] }) },
    onError: e => setError(errorMessage(e, "The barcode could not be added.")),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => apiClient.delete(`/api/v1/catalogue/items/${itemId}/barcodes/${id}`),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: key }) },
    onError: e => setError(errorMessage(e, "The barcode could not be removed.")),
  })
  const typed = () => { const p = barcodeProblem(code); if (p) { setError(p); return }; add.mutate(false) }

  return (
    <div style={{ display: "grid", gap: 10 }}>
      {error && <ErrorBanner message={error} />}
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: 0 }}>The item's own barcode is set on its details. Add more here, for example the case or a supplier's code: scanning any of them finds this item.</p>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading…</p>}
      {!list.isLoading && (list.data ?? []).length === 0 && <p style={{ fontSize: 13 }}>No extra barcodes.</p>}
      <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 4 }}>
        {(list.data ?? []).map(b => (
          <li key={b.id} style={{ display: "flex", gap: 10, alignItems: "center", fontSize: 13 }}>
            <code>{b.barcode}</code><span style={{ color: "var(--hf-text-muted)", flex: 1 }}>{b.note ?? ""}</span>
            {canWrite && <button type="button" style={linkBtn} onClick={() => remove.mutate(b.id)} aria-label={`Remove ${b.barcode}`}>Remove</button>}
          </li>
        ))}
      </ul>
      {canWrite && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Barcode" style={{ ...inp, width: 190 }} placeholder="Scan or type a barcode" value={code} onChange={e => setCode(e.target.value)} />
          <input aria-label="Note" style={{ ...inp, width: 170 }} placeholder="Note, e.g. Case of 12" value={note} onChange={e => setNote(e.target.value)} />
          <button type="button" style={primaryBtn} disabled={add.isPending} onClick={typed}>Add</button>
          <button type="button" style={linkBtn} disabled={add.isPending} onClick={() => add.mutate(true)}>Make an in-store barcode</button>
        </div>
      )}
    </div>
  )
}
