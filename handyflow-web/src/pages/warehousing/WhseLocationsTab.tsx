// src/pages/warehousing/WhseLocationsTab.tsx
//
// The operator's OWN warehouse location/bin structure — not per-client
// (see WhseLocationController's own Javadoc, confirmed via source read).
// GET /api/v1/warehousing/locations is unpaginated (a List, not a Page).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { Plus, MapPin, X, Power, PowerOff, Trash2, Pencil } from "lucide-react"
import { apiClient } from "../../api/client"
import { WHSE_ACCENT, WHSE_ACCENT_TEXT } from "./constants"
import WhseFloorMap from "./WhseFloorMap"
import WhseWarehouseSelect, { useWarehouses } from "./WhseWarehouseSelect"
import { pickWarehouse, scope } from "./warehouses"
import { usePermission, usePermissions } from "../../hooks/usePermission"
import { WHSE_LOCATIONS } from "./whsePermissions"

interface LocationResponse {
  id: string; code: string; zone: string | null; description: string | null
  capacityUnits: number | null; active: boolean
}

const inputStyle: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", fontFamily: "inherit" }
const labelStyle: React.CSSProperties = { fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5, display: "block" }

function LocationFormModal({ initial, warehouseId, onClose }: { initial?: LocationResponse; warehouseId?: string; onClose: () => void }) {
  const qc = useQueryClient()
  const [form, setForm] = useState({
    code: initial?.code ?? "", zone: initial?.zone ?? "", description: initial?.description ?? "",
    capacityUnits: initial?.capacityUnits?.toString() ?? "",
  })

  const save = useMutation({
    mutationFn: async () => {
      const body = {
        code: form.code, zone: form.zone || null, description: form.description || null,
        capacityUnits: form.capacityUnits.trim() === "" ? null : parseInt(form.capacityUnits, 10),
        ...(warehouseId && !initial ? { warehouseId } : {}),
      }
      return initial
        ? apiClient.put(`/api/v1/warehousing/locations/${initial.id}`, body)
        : apiClient.post("/api/v1/warehousing/locations", body)
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["whse-locations"] }); onClose() },
  })

  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.4)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 50 }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 420 }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18 }}>
          <p style={{ fontSize: 15, fontWeight: 800, color: "var(--hf-text)", margin: 0 }}>{initial ? "Edit location" : "Add a location"}</p>
          <button onClick={onClose} style={{ background: "none", border: "none", cursor: "pointer" }}><X size={18} style={{ color: 'var(--hf-text-faint)' }} /></button>
        </div>
        <div style={{ display: "grid", gap: 12 }}>
          <div><label style={labelStyle}>Code *</label><input style={inputStyle} value={form.code} onChange={e => setForm({ ...form, code: e.target.value })} placeholder="e.g. A-01-03" /></div>
          <div><label style={labelStyle}>Zone</label><input style={inputStyle} value={form.zone} onChange={e => setForm({ ...form, zone: e.target.value })} placeholder="e.g. Cold storage" /></div>
          <div><label style={labelStyle}>Description</label><input style={inputStyle} value={form.description} onChange={e => setForm({ ...form, description: e.target.value })} /></div>
          <div><label style={labelStyle}>Capacity (units)</label><input type="number" style={inputStyle} value={form.capacityUnits} onChange={e => setForm({ ...form, capacityUnits: e.target.value })} /></div>
        </div>
        {save.isError && <p style={{ color: "var(--hf-danger-text)", fontSize: 12, marginTop: 12 }}>{(save.error as any)?.response?.data?.message ?? "Could not save this location"}</p>}
        <button onClick={() => save.mutate()} disabled={!form.code || save.isPending}
          style={{ marginTop: 18, width: "100%", padding: "11px", borderRadius: 8, border: "none", background: WHSE_ACCENT, color: "var(--hf-text-on-solid)", fontSize: 13.5, fontWeight: 700, cursor: "pointer", opacity: (!form.code || save.isPending) ? 0.6 : 1 }}>
          {save.isPending ? "Saving…" : initial ? "Save changes" : "Add location"}
        </button>
      </div>
    </div>
  )
}

export default function WhseLocationsTab() {
  const canEdit = usePermissions(WHSE_LOCATIONS)
  const canDelete = usePermission("WAREHOUSING_ADMIN")
  const qc = useQueryClient()
  const [showForm, setShowForm] = useState(false)
  const [editing, setEditing] = useState<LocationResponse | null>(null)
  const [view, setView] = useState<"list" | "map">("list")
  const [chosen, setChosen] = useState<string | undefined>(undefined)
  const warehouseId = pickWarehouse(useWarehouses(), chosen) // undefined when there is only one warehouse

  const { data: locations = [], isLoading } = useQuery<LocationResponse[]>({
    queryKey: ["whse-locations", warehouseId ?? "all"],
    queryFn: async () => (await apiClient.get("/api/v1/warehousing/locations", scope(warehouseId))).data,
  })

  const deactivate = useMutation({
    mutationFn: async (id: string) => apiClient.post(`/api/v1/warehousing/locations/${id}/deactivate`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["whse-locations"] }),
  })
  const reactivate = useMutation({
    mutationFn: async (id: string) => apiClient.post(`/api/v1/warehousing/locations/${id}/reactivate`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["whse-locations"] }),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => apiClient.delete(`/api/v1/warehousing/locations/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["whse-locations"] }),
  })

  const viewToggle = (
    <div role="tablist" aria-label="Locations view" style={{ display: "inline-flex", border: "1px solid var(--hf-border)", borderRadius: 8, overflow: "hidden", marginBottom: 14 }}>
      {(["list", "map"] as const).map(v => (
        <button key={v} role="tab" aria-selected={view === v} onClick={() => setView(v)}
          style={{ padding: "7px 16px", border: "none", fontSize: 12.5, fontWeight: 600, cursor: "pointer", background: view === v ? WHSE_ACCENT : "var(--hf-surface)", color: view === v ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
          {v === "list" ? "List" : "Floor map"}
        </button>
      ))}
    </div>
  )

  const picker = <WhseWarehouseSelect value={warehouseId} onChange={setChosen} />
  if (view === "map") return <div>{viewToggle}{picker}<WhseFloorMap warehouseId={warehouseId} /></div>

  return (
    <div>
      {viewToggle}{picker}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16 }}>
        <p style={{ fontSize: 13, color: "var(--hf-text-faint)", margin: 0 }}>{locations.length} location{locations.length === 1 ? "" : "s"}</p>
        {canEdit && <button onClick={() => setShowForm(true)}
          style={{ display: "flex", alignItems: "center", gap: 6, background: WHSE_ACCENT, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={15} /> Add location
        </button>}
      </div>

      {isLoading ? (
        <p style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>Loading…</p>
      ) : locations.length === 0 ? (
        <p style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>No locations set up yet.</p>
      ) : (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(220px, 1fr))", gap: 10 }}>
          {locations.map(l => (
            <div key={l.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, opacity: l.active ? 1 : 0.55 }}>
              <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 6 }}>
                <MapPin size={14} style={{ color: WHSE_ACCENT_TEXT }} />
                <p style={{ fontSize: 13.5, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>{l.code}</p>
              </div>
              {l.zone && <p style={{ fontSize: 11.5, color: "var(--hf-text-muted)", margin: "0 0 2px" }}>{l.zone}</p>}
              {l.description && <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: "0 0 8px" }}>{l.description}</p>}
              {l.capacityUnits != null && <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: "0 0 8px" }}>Capacity: {l.capacityUnits} units</p>}
              <div style={{ display: "flex", gap: 6, marginTop: 8 }}>
                {canEdit && <button onClick={() => setEditing(l)} style={{ background: "none", border: "1px solid var(--hf-border)", borderRadius: 6, padding: 5, cursor: "pointer" }}><Pencil size={12} style={{ color: 'var(--hf-text-muted)' }} /></button>}
                {canEdit && (l.active ? (
                  <button onClick={() => deactivate.mutate(l.id)} style={{ background: "none", border: "1px solid var(--hf-border)", borderRadius: 6, padding: 5, cursor: "pointer" }}><PowerOff size={12} style={{ color: 'var(--hf-text-faint)' }} /></button>
                ) : (
                  <button onClick={() => reactivate.mutate(l.id)} style={{ background: "none", border: "1px solid var(--hf-border)", borderRadius: 6, padding: 5, cursor: "pointer" }}><Power size={12} style={{ color: 'var(--hf-success-text)' }} /></button>
                ))}
                {canDelete && <button onClick={() => { if (confirm(`Delete location ${l.code}?`)) remove.mutate(l.id) }} style={{ background: "none", border: "1px solid var(--hf-border)", borderRadius: 6, padding: 5, cursor: "pointer" }}><Trash2 size={12} style={{ color: 'var(--hf-danger-text)' }} /></button>}
              </div>
            </div>
          ))}
        </div>
      )}

      {showForm && <LocationFormModal warehouseId={warehouseId} onClose={() => setShowForm(false)} />}
      {editing && <LocationFormModal initial={editing} onClose={() => setEditing(null)} />}
    </div>
  )
}
