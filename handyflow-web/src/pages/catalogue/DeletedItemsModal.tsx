// src/pages/catalogue/DeletedItemsModal.tsx — deleted items, newest first, with a Restore button (they come back as drafts).
import { useState } from "react"
import { useMutation, useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ErrorBanner, Modal } from "./CatalogueKit"
import { cancelBtn, linkBtn } from "./catalogue.styles"
import { errorMessage, type DeletedItem } from "./catalogue.logic"

const inner = <T,>(r: { data: unknown }): T => { const d = r.data as { data?: T } | null; return (d && typeof d === "object" && "data" in d ? d.data : r.data) as T }

export default function DeletedItemsModal({ onClose, onRestored }: { onClose: () => void; onRestored: () => void }) {
  const [error, setError] = useState("")
  const [done, setDone] = useState<string[]>([])
  const list = useQuery<DeletedItem[]>({ queryKey: ["catalogue", "deleted"], queryFn: async () => inner<DeletedItem[]>(await apiClient.get("/api/v1/catalogue/items/deleted")) ?? [] })
  const restore = useMutation({
    mutationFn: async (id: string) => { await apiClient.post(`/api/v1/catalogue/items/${id}/restore`); return id },
    onSuccess: id => { setDone(d => [...d, id]); setError(""); onRestored(); list.refetch() },
    onError: e => setError(errorMessage(e, "The item could not be restored.")),
  })
  const rows = (list.data ?? []).filter(i => !done.includes(i.id))

  return (
    <Modal title="Deleted items" onClose={onClose} wide>
      {error && <ErrorBanner message={error} />}
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 12px" }}>A restored item comes back as a draft, so check it and activate it again. Its variants that were deleted with it come back too.</p>
      {list.isLoading && <p>Loading…</p>}
      {!list.isLoading && rows.length === 0 && <p style={{ fontSize: 13 }}>No deleted items.</p>}
      <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 6 }}>
        {rows.map(i => (
          <li key={i.id} style={{ display: "flex", gap: 10, alignItems: "center", padding: "6px 0", borderBottom: "1px solid var(--hf-border-subtle)" }}>
            <span style={{ flex: 1, fontSize: 13 }}><strong>{i.name}</strong>{i.sku ? ` · ${i.sku}` : ""}{i.variant ? " · variant" : ""}<br /><span style={{ color: "var(--hf-text-muted)", fontSize: 12 }}>Deleted {new Date(i.deletedAt).toLocaleDateString()}</span></span>
            <button type="button" style={linkBtn} disabled={restore.isPending} onClick={() => restore.mutate(i.id)}>Restore</button>
          </li>
        ))}
      </ul>
      <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 14 }}><button type="button" style={cancelBtn} onClick={onClose}>Close</button></div>
    </Modal>
  )
}
