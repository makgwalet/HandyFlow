// src/pages/catalogue/PacksTab.tsx — pack sizes of one item: "Box of 12" holds 12 of the item's own unit.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ErrorBanner } from "./CatalogueKit"
import { inp, linkBtn, primaryBtn } from "./catalogue.styles"
import { errorMessage, packBody, rand, packProblem, type ItemPack } from "./catalogue.logic"

const inner = <T,>(r: { data: unknown }): T => { const d = r.data as { data?: T } | null; return (d && typeof d === "object" && "data" in d ? d.data : r.data) as T }

export default function PacksTab({ itemId, unit, canWrite, canPrice }: { itemId: string; unit: string; canWrite: boolean; canPrice: boolean }) {
  const qc = useQueryClient()
  const key = ["catalogue", "packs", itemId]
  const [name, setName] = useState("")
  const [qty, setQty] = useState("")
  const [price, setPrice] = useState("")
  const [error, setError] = useState("")
  const list = useQuery<ItemPack[]>({ queryKey: key, queryFn: async () => inner<ItemPack[]>(await apiClient.get(`/api/v1/catalogue/items/${itemId}/packs`)) ?? [] })
  const add = useMutation({
    mutationFn: async () => apiClient.post(`/api/v1/catalogue/items/${itemId}/packs`, packBody(name, qty, canPrice ? price : "")),
    onSuccess: () => { setName(""); setQty(""); setPrice(""); setError(""); qc.invalidateQueries({ queryKey: key }) },
    onError: e => setError(errorMessage(e, "The pack could not be added.")),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => apiClient.delete(`/api/v1/catalogue/items/${itemId}/packs/${id}`),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: key }) },
    onError: e => setError(errorMessage(e, "The pack could not be removed.")),
  })
  const submit = () => { const p = packProblem(name, qty, canPrice ? price : ""); if (p) { setError(p); return }; add.mutate() }

  return (
    <div style={{ display: "grid", gap: 10 }}>
      {error && <ErrorBanner message={error} />}
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: 0 }}>A pack says how many of this item's own unit ({unit || "each"}) it holds, so you can buy by the box and sell by the each. The pack price is the unit price times the quantity unless you set one.</p>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading…</p>}
      {!list.isLoading && (list.data ?? []).length === 0 && <p style={{ fontSize: 13 }}>No pack sizes.</p>}
      <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 4 }}>
        {(list.data ?? []).map(p => (
          <li key={p.id} style={{ display: "flex", gap: 10, alignItems: "center", fontSize: 13 }}>
            <strong>{p.name}</strong>
            <span style={{ flex: 1, color: "var(--hf-text-muted)" }}>{Number(p.quantity)} {unit || "each"}{p.price != null ? ` · ${rand(Number(p.price))}${p.ownPrice ? "" : " (calculated)"}` : ""}</span>
            {canWrite && <button type="button" style={linkBtn} onClick={() => remove.mutate(p.id)} aria-label={`Remove ${p.name}`}>Remove</button>}
          </li>
        ))}
      </ul>
      {canWrite && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Pack name" style={{ ...inp, width: 160 }} placeholder="Name, e.g. Box" value={name} onChange={e => setName(e.target.value)} />
          <input aria-label="Quantity in pack" style={{ ...inp, width: 110 }} inputMode="decimal" placeholder="Quantity" value={qty} onChange={e => setQty(e.target.value)} />
          {canPrice && <input aria-label="Pack price" style={{ ...inp, width: 120 }} inputMode="decimal" placeholder="Price (optional)" value={price} onChange={e => setPrice(e.target.value)} />}
          <button type="button" style={primaryBtn} disabled={add.isPending} onClick={submit}>Add pack</button>
        </div>
      )}
    </div>
  )
}
